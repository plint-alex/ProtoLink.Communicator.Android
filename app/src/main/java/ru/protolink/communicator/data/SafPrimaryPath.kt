package ru.protolink.communicator.data

import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.util.Log
import java.io.File
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermission
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.stream.Collectors

/**
 * Resolve primary-external SAF tree URIs to java.io.File paths.
 *
 * DocumentsContract children queries can lag behind shell/MediaProvider creates under the same
 * tree (tester adb mkdir fixtures). Sync snapshot/read must still see those paths so ApplyLocal
 * can upload (Win File.Exists parity on the mapped root).
 *
 * Under targetSdk 34 without MANAGE_EXTERNAL_STORAGE, [File.listFiles] on Documents/ often returns
 * null even when the path exists — prefer [listChildNames] (Os.listdir) + [flushListing] before SAF
 * re-query. This is a SAF FS peculiarity only — not a second SyncEngine path.
 */
object SafPrimaryPath {
    private const val TAG = "ProtoLinkSaf"
    private const val EXTERNAL_AUTHORITY = "com.android.externalstorage.documents"
    private const val PRIMARY_PREFIX = "primary:"
    /** Default wait after MediaScanner for root flush (adb mkdir → DocumentsContract). */
    const val FLUSH_WAIT_ROOT_MS = 1_500L
    /** Nested merge: Os.listdir already sees shell creates — do not block 1.5s×dirs (Force starve). */
    const val FLUSH_WAIT_NESTED_MS = 0L

    /** Absolute File for [treeUri] + optional relative path, or null when not a primary tree. */
    fun tryResolve(treeUri: Uri, relativePath: String = ""): File? {
        if (treeUri.authority != EXTERNAL_AUTHORITY) return null
        val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            ?: return null
        if (!docId.startsWith(PRIMARY_PREFIX)) return null
        val underPrimary = docId.removePrefix(PRIMARY_PREFIX).trim('/')
        val base = if (underPrimary.isEmpty()) {
            File("/storage/emulated/0")
        } else {
            File("/storage/emulated/0", underPrimary)
        }
        val rel = relativePath.replace('\\', '/').trim('/')
        val target = if (rel.isEmpty()) base else File(base, rel)
        return target
    }

    fun tryResolveExisting(treeUri: Uri, relativePath: String = ""): File? =
        tryResolve(treeUri, relativePath)?.takeIf { it.exists() }

    /** Present dest: File.exists or parent still lists the name after FUSE hide. */
    fun destPresentForWrite(file: File): Boolean {
        if (file.exists()) return true
        val parent = file.parentFile ?: return false
        val want = file.name
        return listChildNames(parent).any { it.equals(want, ignoreCase = true) }
    }

    /**
     * Dest still on media. Os.stat sees chmod 000 when File.exists and listing are blind.
     * ENOENT is media-absent — do not treat a later open EACCES as present.
     */
    fun mappedDestPresent(file: File): Boolean {
        if (destPresentForWrite(file)) return true
        return osStatPresent(file) == true
    }

    /**
     * Present dest that the app cannot read is SLK1 lock only when mode is chmod 000.
     * Leftover-owner chmod 660 can fail File.canRead while mode bits stay non-zero —
     * that dest rematerializes, it is not a lock.
     */
    fun mappedDestUnreadableLock(file: File): Boolean {
        if (!mappedDestPresent(file) || file.isDirectory) return false
        if (file.exists() && file.canRead()) return false
        val mode = destModeBits(file)
        if (mode != null && (mode and 0x1FF) != 0) return false
        return true
    }

    /** POSIX mode bits from Os.stat on media, else NIO; null when the FS hides them. */
    fun destModeBits(file: File): Int? {
        val path = file.absolutePath.replace('\\', '/')
        if (path.contains("/storage/emulated/") || path.contains("/data/media/")) {
            return try {
                val os = Class.forName("android.system.Os")
                val stat = os.getMethod("stat", String::class.java).invoke(null, file.absolutePath)
                stat.javaClass.getField("st_mode").getInt(stat)
            } catch (_: Exception) {
                null
            }
        }
        return try {
            posixModeBits(Files.getPosixFilePermissions(file.toPath()))
        } catch (_: Exception) {
            null
        }
    }

    private fun posixModeBits(perms: Set<PosixFilePermission>): Int {
        var mode = 0
        if (PosixFilePermission.OWNER_READ in perms) mode = mode or 0x100
        if (PosixFilePermission.OWNER_WRITE in perms) mode = mode or 0x080
        if (PosixFilePermission.OWNER_EXECUTE in perms) mode = mode or 0x040
        if (PosixFilePermission.GROUP_READ in perms) mode = mode or 0x020
        if (PosixFilePermission.GROUP_WRITE in perms) mode = mode or 0x010
        if (PosixFilePermission.GROUP_EXECUTE in perms) mode = mode or 0x008
        if (PosixFilePermission.OTHERS_READ in perms) mode = mode or 0x004
        if (PosixFilePermission.OTHERS_WRITE in perms) mode = mode or 0x002
        if (PosixFilePermission.OTHERS_EXECUTE in perms) mode = mode or 0x001
        return mode
    }

    private fun osStatPresent(file: File): Boolean? {
        val path = file.absolutePath.replace('\\', '/')
        // JVM unit tests use Temp folders. Os.stat is the Android media probe.
        if (!path.contains("/storage/emulated/") && !path.contains("/data/media/")) return null
        return try {
            val os = Class.forName("android.system.Os")
            os.getMethod("stat", String::class.java).invoke(null, file.absolutePath)
            true
        } catch (_: ClassNotFoundException) {
            null
        } catch (_: Exception) {
            // chmod 000 still stats. Failed stat is media-absent, not a lock.
            false
        }
    }

    /**
     * Primary mapped write after a shell rm can hit MediaProvider EEXIST while File is
     * already gone. Overwrite or recreate — rematerialize must land Cloud bytes, not
     * fall through to DeleteEntity. A second EEXIST on the recovery create is the same class.
     */
    fun writeBytesOverwrite(
        file: File,
        bytes: ByteArray,
        context: Context? = null,
        treeUri: Uri? = null,
        relativePath: String = "",
        writer: (File, ByteArray) -> Unit = { dest, payload -> dest.writeBytes(payload) }
    ) {
        file.parentFile?.mkdirs()
        if (mappedDestUnreadableLock(file)) {
            throw java.io.FileNotFoundException(
                "${file.absolutePath}: open failed: EACCES (Permission denied)"
            )
        }
        try {
            writer(file, bytes)
            return
        } catch (e: Exception) {
            if (isAccessDenied(e) && mappedDestUnreadableLock(file)) throw e
            if (isAccessDenied(e)) {
                rematerializeAfterDeniedWrite(file, bytes, writer)
                return
            }
            if (!isAlreadyExists(e)) throw e
        }
        landAfterAlreadyExists(file, bytes, context, treeUri, relativePath, writer)
    }

    /**
     * Existing dest can stay MediaProvider-denied after chmod lift. True-missing rematerialize
     * works because the leaf is gone — delete then create the same way.
     */
    private fun rematerializeAfterDeniedWrite(
        file: File,
        bytes: ByteArray,
        writer: (File, ByteArray) -> Unit = { dest, payload -> dest.writeBytes(payload) }
    ) {
        unlinkMappedDest(file)
        if (destPresentForWrite(file)) {
            throw java.io.FileNotFoundException(
                "${file.absolutePath}: open failed: EACCES (Permission denied)"
            )
        }
        file.parentFile?.mkdirs()
        writer(file, bytes)
    }

    /**
     * MediaProvider EEXIST after FUSE-first rm: File and listing can both be absent
     * while create still reports File exists. Retry after unlink; then clear the
     * MediaProvider ghost and write through the guessed SAF document.
     */
    private fun landAfterAlreadyExists(
        file: File,
        bytes: ByteArray,
        context: Context?,
        treeUri: Uri?,
        relativePath: String,
        writer: (File, ByteArray) -> Unit
    ) {
        if (destPresentForWrite(file)) {
            try {
                writer(file, bytes)
                return
            } catch (e: Exception) {
                if (isAccessDenied(e) && mappedDestUnreadableLock(file)) throw e
                if (isAccessDenied(e)) {
                    rematerializeAfterDeniedWrite(file, bytes, writer)
                    return
                }
                if (!isAlreadyExists(e)) throw e
            }
        }
        repeat(2) {
            unlinkMappedDest(file)
            file.parentFile?.mkdirs()
            try {
                writer(file, bytes)
                return
            } catch (e: Exception) {
                if (isAccessDenied(e) && mappedDestUnreadableLock(file)) throw e
                if (isAccessDenied(e) && !mappedDestPresent(file)) {
                    rematerializeAfterDeniedWrite(file, bytes, writer)
                    return
                }
                if (!isAlreadyExists(e) && !isAccessDenied(e)) throw e
            }
        }
        clearMappedDestGhost(file, context, treeUri, relativePath)
        unlinkMappedDest(file)
        file.parentFile?.mkdirs()
        try {
            writer(file, bytes)
            return
        } catch (e: Exception) {
            if (isAccessDenied(e) && mappedDestUnreadableLock(file)) throw e
            if (!isAlreadyExists(e) && !isAccessDenied(e)) throw e
        }
        if (context != null && treeUri != null &&
            writeViaGuessedSafDocument(context, treeUri, relativePath, file, bytes)
        ) {
            return
        }
        unlinkMappedDest(file)
        file.parentFile?.mkdirs()
        writer(file, bytes)
    }

    private fun unlinkMappedDest(file: File) {
        runCatching { file.delete() }
        runCatching {
            val os = Class.forName("android.system.Os")
            os.getMethod("remove", String::class.java).invoke(null, file.absolutePath)
        }
    }

    private fun clearMappedDestGhost(
        file: File,
        context: Context?,
        treeUri: Uri?,
        relativePath: String
    ) {
        unlinkMappedDest(file)
        if (context == null) return
        runCatching {
            MediaScannerConnection.scanFile(
                context,
                arrayOf(file.absolutePath),
                null,
                null
            )
        }
        val path = file.absolutePath
        runCatching {
            context.contentResolver.delete(
                MediaStore.Files.getContentUri("external"),
                "${MediaStore.MediaColumns.DATA}=?",
                arrayOf(path)
            )
        }
        if (treeUri == null) return
        val n = relativePath.replace('\\', '/').trim('/').ifEmpty { file.name }
        runCatching {
            DocumentsContract.deleteDocument(
                context.contentResolver,
                SafTreeLister.documentUri(treeUri, NotesTreeBuilder.folderDocumentId(treeUri, n))
            )
        }
    }

    private fun writeViaGuessedSafDocument(
        context: Context,
        treeUri: Uri,
        relativePath: String,
        file: File,
        bytes: ByteArray
    ): Boolean {
        val n = relativePath.replace('\\', '/').trim('/').ifEmpty { file.name }
        val docUri = SafTreeLister.documentUri(
            treeUri,
            NotesTreeBuilder.folderDocumentId(treeUri, n)
        )
        if (writeSafUri(context, docUri, bytes)) return true
        runCatching {
            DocumentsContract.deleteDocument(context.contentResolver, docUri)
        }
        val parent = n.substringBeforeLast('/', missingDelimiterValue = "")
        val name = n.substringAfterLast('/')
        val parentId = NotesTreeBuilder.folderDocumentId(treeUri, parent)
        val parentUri = SafTreeLister.documentUri(treeUri, parentId)
        val created = runCatching {
            DocumentsContract.createDocument(
                context.contentResolver,
                parentUri,
                mimeForMappedName(name),
                name
            )
        }.getOrNull()
        val target = created ?: docUri
        return writeSafUri(context, target, bytes)
    }

    private fun writeSafUri(context: Context, uri: Uri, bytes: ByteArray): Boolean =
        runCatching {
            context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                out.write(bytes)
                out.flush()
            } ?: return false
            true
        }.getOrDefault(false)

    private fun mimeForMappedName(name: String): String = when {
        name.endsWith(".html", true) || name.endsWith(".htm", true) -> "text/html"
        name.endsWith(".md", true) -> "text/markdown"
        name.endsWith(".txt", true) -> "text/plain"
        else -> "application/octet-stream"
    }

    fun isAccessDenied(error: Throwable): Boolean {
        var cur: Throwable? = error
        while (cur != null) {
            val msg = cur.message ?: ""
            if (msg.contains("EACCES", ignoreCase = true) ||
                msg.contains("Permission denied", ignoreCase = true) ||
                msg.contains("EPERM", ignoreCase = true)
            ) {
                return true
            }
            cur = cur.cause
        }
        return false
    }

    fun isAlreadyExists(error: Throwable): Boolean {
        var cur: Throwable? = error
        while (cur != null) {
            val msg = cur.message ?: ""
            if (msg.contains("EEXIST", ignoreCase = true) ||
                msg.contains("File exists", ignoreCase = true)
            ) {
                return true
            }
            cur = cur.cause
        }
        return false
    }

    /**
     * Win GetDirectories/GetFiles decision for one Os.listdir name under a primary root.
     * Real directory or non-empty laggy dir → Directory; readable file → File; else Omit
     * (no ghost folder stubs — those blocked [LocalChange.Removed] after shell rm on 1.0.111).
     * Do not open inputStream (OEM hang risk on unlistable names → sticky Syncing).
     */
    enum class PrimaryChildKind { Directory, File, Omit }

    fun classifyPrimaryChild(child: File): PrimaryChildKind {
        if (child.isDirectory) return PrimaryChildKind.Directory
        if (child.isFile) return PrimaryChildKind.File
        if (!child.exists()) return PrimaryChildKind.Omit
        // Laggy directory metadata with visible kids (DocumentsContract mkdir race).
        val kids = listChildNames(child).filter { it != "." && it != ".." }
        if (kids.isNotEmpty()) return PrimaryChildKind.Directory
        return PrimaryChildKind.Omit
    }

    /**
     * Same decision as [classifyPrimaryChild], but [Os.listdir] already named this child.
     * Scoped-storage [File.isFile]/[File.exists] can be false for real files the SAF UI
     * still lists (adb MSC3 fixtures). Treat that listed name as File — never a folder stub.
     */
    fun classifyListedPrimaryChild(child: File): PrimaryChildKind {
        val kind = classifyPrimaryChild(child)
        if (kind != PrimaryChildKind.Omit) return kind
        return PrimaryChildKind.File
    }

    /**
     * Child names under a primary directory. Union [File.list], [Files.list], and
     * reflective `android.system.Os.listdir`. Returning [File.list] alone hid MSC3
     * fixture files when scoped storage listed folders only (Cloud stayed folders-only).
     */
    fun listChildNames(dir: File): List<String> {
        val names = linkedSetOf<String>()
        dir.list()?.let { names.addAll(it) }
        runCatching {
            Files.list(dir.toPath()).use { stream ->
                stream.map { it.fileName.toString() }.collect(Collectors.toList())
            }
        }.onSuccess { names.addAll(it) }
        runCatching {
            val os = Class.forName("android.system.Os")
            val method = os.getMethod("listdir", String::class.java)
            @Suppress("UNCHECKED_CAST")
            (method.invoke(null, dir.absolutePath) as? Array<String>)?.toList().orEmpty()
        }.onSuccess { names.addAll(it) }
        return names.toList()
    }

    /**
     * Nudge MediaProvider + DocumentsContract so ExternalStorageProvider re-lists shell creates.
     * Best-effort; failures must not abort Sync.
     *
     * @param waitMs max wait for MediaScanner callback. Root snapshot may use
     * [FLUSH_WAIT_ROOT_MS]; per-directory File merge must use [FLUSH_WAIT_NESTED_MS] (0) —
     * Win SnapshotFs has no per-dir sleep; 1.5s×folders starved Force before first Api
     * (1.0.103 FORCE_UPLOAD_STUCK_NO_PROGRESS residual).
     */
    fun flushListing(
        context: Context,
        treeUri: Uri,
        relativePath: String = "",
        waitMs: Long = FLUSH_WAIT_ROOT_MS
    ) {
        val dir = tryResolve(treeUri, relativePath) ?: return
        runCatching {
            val rootId = DocumentsContract.getTreeDocumentId(treeUri)
            val rel = relativePath.replace('\\', '/').trim('/')
            val parentId = if (rel.isEmpty()) rootId else "$rootId/$rel"
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentId)
            context.contentResolver.notifyChange(childrenUri, null)
        }.onFailure { e ->
            Log.d(TAG, "notifyChange soft-fail: ${e.message}")
        }
        if (!dir.exists()) return
        if (waitMs <= 0L) {
            runCatching {
                MediaScannerConnection.scanFile(
                    context,
                    arrayOf(dir.absolutePath),
                    null,
                    null
                )
            }
            return
        }
        val latch = CountDownLatch(1)
        runCatching {
            MediaScannerConnection.scanFile(
                context,
                arrayOf(dir.absolutePath),
                null
            ) { _, _ -> latch.countDown() }
        }.onFailure {
            latch.countDown()
        }
        runCatching { latch.await(waitMs, TimeUnit.MILLISECONDS) }
    }
}
