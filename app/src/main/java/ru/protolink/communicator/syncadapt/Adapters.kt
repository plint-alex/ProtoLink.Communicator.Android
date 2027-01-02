package ru.protolink.communicator.syncadapt

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.withTimeoutOrNull
import ru.protolink.communicator.data.CloudCodes
import ru.protolink.communicator.data.CloudEntityClassify
import ru.protolink.communicator.data.NotesTreeBuilder
import ru.protolink.communicator.data.SafChildResolve
import ru.protolink.communicator.data.SafDocumentSize
import ru.protolink.communicator.data.SafPrimaryPath
import ru.protolink.communicator.data.SafPrimarySnapshot
import ru.protolink.communicator.data.SafTreeLister
import java.io.File
import ru.protolink.communicator.data.api.AddEntitiesItemRequest
import ru.protolink.communicator.data.api.AddEntitiesRequest
import ru.protolink.communicator.data.api.AddEntityRequest
import ru.protolink.communicator.data.api.AddParentRequest
import ru.protolink.communicator.data.api.AddValueRequest
import ru.protolink.communicator.data.api.DeleteEntityRequest
import ru.protolink.communicator.data.api.GetEntitiesRequest
import ru.protolink.communicator.data.api.ProtoLinkApi
import ru.protolink.communicator.data.api.RemoveParentRequest
import ru.protolink.communicator.sync.engine.ContentHashUtil
import ru.protolink.communicator.sync.engine.PathUtil
import ru.protolink.communicator.sync.engine.SyncEngine
import ru.protolink.communicator.sync.engine.SyncLockedFile
import ru.protolink.communicator.sync.engine.SyncMissingLocalPath
import ru.protolink.communicator.sync.model.FsEntry
import ru.protolink.communicator.sync.model.RemoteEntry
import ru.protolink.communicator.sync.ports.LocalFileSystem
import ru.protolink.communicator.sync.ports.RemoteCloud
import ru.protolink.communicator.sync.ports.RemoteCreateItem
import ru.protolink.communicator.util.EntityMeta
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.time.Instant
import java.time.OffsetDateTime

class ApiRemoteCloud(private val api: ProtoLinkApi) : RemoteCloud {
    override suspend fun listChildrenPaged(parentId: String, includeValues: Boolean): List<RemoteEntry> {
        return listChildrenOfParents(listOf(parentId), includeValues)
    }

    override suspend fun listChildrenOfParents(
        parentIds: List<String>,
        includeValues: Boolean
    ): List<RemoteEntry> {
        val distinct = parentIds.distinct().filter { it.isNotEmpty() }
        if (distinct.isEmpty()) return emptyList()
        val parentSet = distinct.toSet()
        val matchAny = distinct.size > 1
        val all = mutableListOf<RemoteEntry>()
        var skip = 0
        val take = 200
        while (true) {
            val page = api.getEntities(
                GetEntitiesRequest(
                    parentIds = distinct,
                    skip = skip,
                    take = take,
                    includeValues = includeValues,
                    parentIdsMatchAny = matchAny
                )
            )
            for (e in page) {
                val isFolder = CloudEntityClassify.isFolder(e.typeEntityId, e.code)
                val isFile = CloudEntityClassify.isFile(e.typeEntityId, e.code)
                if (!isFolder && !isFile) continue
                // Same name resolver as Cloud UI (EntityMeta). Old adapter returned null and
                // skipped — Sync never walked folders Cloud listed → mapped ghosts (NFR-SYNC-1 /
                // #android-mapped-missing-local). Only skip synthetic unnamed CloudFiles when
                // Values were requested (Win parity). Structure-only lists keep synthetics so
                // warm WalkRemote can match meta by id.
                val name = EntityMeta.displayName(e)
                if (includeValues && EntityMeta.isSyntheticCloudFileDisplayName(e, name)) continue
                val parentId = e.mainParentId?.takeIf { it in parentSet }
                    ?: distinct.singleOrNull()
                    ?: continue
                all.add(
                    RemoteEntry(
                        id = e.id,
                        parentId = parentId,
                        name = name,
                        isFolder = isFolder,
                        updateTime = parseTime(e.updateTime)
                    )
                )
            }
            if (page.size < take) break
            skip += take
        }
        return all
    }

    override suspend fun getEntitiesByIds(ids: List<String>, includeValues: Boolean): List<RemoteEntry> {
        if (ids.isEmpty()) return emptyList()
        val all = mutableListOf<RemoteEntry>()
        val take = 200
        for (chunk in ids.distinct().chunked(take)) {
            var skip = 0
            while (true) {
                val page = api.getEntities(
                    GetEntitiesRequest(
                        ids = chunk,
                        skip = skip,
                        take = take,
                        includeValues = includeValues
                    )
                )
                for (e in page) {
                    val isFolder = CloudEntityClassify.isFolder(e.typeEntityId, e.code)
                    val isFile = CloudEntityClassify.isFile(e.typeEntityId, e.code)
                    if (!isFolder && !isFile) continue
                    val name = EntityMeta.displayName(e)
                    if (includeValues && EntityMeta.isSyntheticCloudFileDisplayName(e, name)) continue
                    all.add(
                        RemoteEntry(
                            id = e.id,
                            parentId = "",
                            name = name,
                            isFolder = isFolder,
                            updateTime = parseTime(e.updateTime)
                        )
                    )
                }
                if (page.size < take) break
                skip += take
            }
        }
        return all
    }

    override suspend fun addFolder(parentId: String, name: String): String {
        val res = api.addEntity(
            AddEntityRequest(
                code = CloudCodes.CLOUD_FOLDER,
                parentIds = listOf(parentId),
                values = listOf(AddValueRequest(value = name, parentIds = listOf(CloudCodes.NAME_TYPE_ID)))
            )
        )
        val id = res.id ?: error("AddEntity folder returned empty id")
        // Win CloudApiService.AddEntityAsync re-asserts NAME_TYPE after CloudFolder create so
        // GetDisplayName never sticks on folder-{guid} (empty-folder Sync materialize path).
        reassertFolderDisplayName(id, name)
        return id
    }

    private suspend fun reassertFolderDisplayName(entityId: String, name: String) {
        if (!EntityMeta.shouldReassertDisplayName(entityId, name, isFolder = true)) return
        api.addValue(entityId, AddValueRequest(value = name, parentIds = listOf(CloudCodes.NAME_TYPE_ID)))
    }

    override suspend fun addFile(parentId: String, name: String, bytes: ByteArray, mimeType: String): String {
        val res = api.addEntity(
            AddEntityRequest(
                code = CloudCodes.CLOUD_FILE,
                parentIds = listOf(parentId),
                values = listOf(AddValueRequest(value = name, parentIds = listOf(CloudCodes.NAME_TYPE_ID)))
            )
        )
        val id = res.id ?: error("AddEntity file returned empty id")
        uploadFile(id, name, bytes, mimeType)
        return id
    }

    override suspend fun addEntities(items: List<RemoteCreateItem>): List<String> {
        if (items.isEmpty()) return emptyList()
        val body = AddEntitiesRequest(
            items = items.map { item ->
                AddEntitiesItemRequest(
                    code = if (item.isFolder) CloudCodes.CLOUD_FOLDER else CloudCodes.CLOUD_FILE,
                    parentIds = listOf(item.parentId),
                    values = listOf(
                        AddValueRequest(value = item.name, parentIds = listOf(CloudCodes.NAME_TYPE_ID))
                    ),
                    tempId = item.tempId
                )
            }
        )
        val res = api.addEntities(body)
        val ids = res.ids ?: error("AddEntities returned null ids")
        if (ids.size != items.size) {
            error("AddEntities returned ${ids.size} ids for ${items.size} items")
        }
        for (i in items.indices) {
            val item = items[i]
            if (item.isFolder) {
                reassertFolderDisplayName(ids[i], item.name)
            }
        }
        return ids
    }

    override suspend fun uploadFile(entityId: String, name: String, bytes: ByteArray, mimeType: String) {
        val body = bytes.toRequestBody(mimeType.toMediaTypeOrNull())
        val part = MultipartBody.Part.createFormData("File", name, body)
        val idBody = entityId.toRequestBody("text/plain".toMediaTypeOrNull())
        api.addFile(idBody, part)
        // Always re-assert name after blob upload so entity UpdateTime bumps even when
        // server-side mime/name rewrite in addFile is skipped or fails silently.
        // Other clients (Windows) use UpdateTime + Content-Length to decide Read.
        if (name.isNotBlank() && !name.equals("file-${entityId.replace("-", "")}", ignoreCase = true)) {
            api.addValue(entityId, AddValueRequest(value = name, parentIds = listOf(CloudCodes.NAME_TYPE_ID)))
        }
    }

    override suspend fun downloadFile(entityId: String): ByteArray? {
        // Win RemoteDownloadBudget 45s — soft-fail null on timeout (do not abort reconcile).
        return withTimeoutOrNull(SyncEngine.remoteDownloadBudgetMs) {
            val resp = api.getFile(entityId)
            if (!resp.isSuccessful) return@withTimeoutOrNull null
            resp.body()?.bytes()
        }
    }

    override suspend fun fileSize(entityId: String): Long? {
        // Headers only. OpenResty often omits Content-Length (chunked) — return null then.
        // Never read the body here: enrich-all-files stalled mapped sync forever.
        // Same-size edits use ContentHash / unseeded remote hash probe in SyncEngine instead.
        val resp = api.getFile(entityId)
        if (!resp.isSuccessful) return null
        val body = resp.body() ?: return null
        return try {
            val len = body.contentLength()
            if (len > 0L) len else null
        } finally {
            body.close()
        }
    }

    override suspend fun rename(entityId: String, newName: String) {
        api.addValue(entityId, AddValueRequest(value = newName, parentIds = listOf(CloudCodes.NAME_TYPE_ID)))
    }

    override suspend fun move(entityId: String, oldParentId: String, newParentId: String) {
        api.removeParent(RemoveParentRequest(entityId, oldParentId))
        api.addParent(AddParentRequest(entityId, newParentId))
    }

    override suspend fun delete(entityId: String) {
        api.deleteEntity(DeleteEntityRequest(entityId))
    }

    private fun parseTime(s: String?): Instant? =
        s?.let { runCatching { OffsetDateTime.parse(it).toInstant() }.getOrNull() }
}

/** Local FS over a persisted SAF tree URI (rootPath = content://... tree). */
class SafLocalFileSystem(private val context: Context) : LocalFileSystem {
    private fun treeUri(rootPath: String): Uri = Uri.parse(rootPath)

    /**
     * Real byte length for a SAF document — Win FileInfo.Length cost model.
     * Do **not** use [InputStream.available] (OEM 0) or full-stream [readBytes] (1.0.104 Force starve).
     */
    private fun uriByteLength(
        uri: Uri,
        tree: Uri? = null,
        relativePath: String? = null,
        listedSize: Long? = null
    ): Long {
        val primary = if (tree != null && relativePath != null) {
            SafPrimaryPath.tryResolveExisting(tree, relativePath)
        } else {
            null
        }
        return SafDocumentSize.lengthBytes(context, uri, primary, listedSize)
    }

    private fun uriContentHash(uri: Uri, tree: Uri? = null, relativePath: String? = null): String {
        if (tree != null && relativePath != null) {
            val file = SafPrimaryPath.tryResolveExisting(tree, relativePath)
            if (file != null && file.isFile) {
                return runCatching { ContentHashUtil.sha256Hex(file.readBytes()) }.getOrDefault("")
            }
        }
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { ContentHashUtil.sha256Hex(it.readBytes()) } ?: ""
        }.getOrDefault("")
    }

    private fun root(rootPath: String): DocumentFile =
        DocumentFile.fromTreeUri(context, treeUri(rootPath))
            ?: error("Invalid tree URI $rootPath")

    private fun find(rootPath: String, relativePath: String): DocumentFile? {
        val tree = treeUri(rootPath)
        val n = relativePath.replace('\\', '/').trim('/')
        if (n.isEmpty()) return root(rootPath)

        // Prefer DocumentsContract ids — DocumentFile.listFiles misses leaf files on some OEMs
        // and SingleDocumentFile.listFiles throws UnsupportedOperationException (Force abort after heal).
        val docId = NotesTreeBuilder.folderDocumentId(tree, n)
        val byId = DocumentFile.fromSingleUri(context, SafTreeLister.documentUri(tree, docId))
        if (byId != null && byId.exists()) return byId

        var curId = SafTreeLister.treeDocumentId(tree)
        for (part in n.split('/').filter { it.isNotEmpty() }) {
            val listed = SafTreeLister.listChildren(context, tree, curId)
                .map { it.name to it.documentId }
            val nextId = SafChildResolve.nextChildDocumentId(listed, part, curId) { guessId ->
                val uri = SafTreeLister.documentUri(tree, guessId)
                val doc = DocumentFile.fromSingleUri(context, uri)
                doc != null && doc.exists()
            } ?: return null
            curId = nextId
        }
        return DocumentFile.fromSingleUri(context, SafTreeLister.documentUri(tree, curId))
            ?.takeIf { it.exists() }
    }

    override fun snapshot(
        rootPath: String,
        computeContentHashes: Boolean,
        skipRelativePath: ((String) -> Boolean)?
    ): List<FsEntry> = snapshot(rootPath, computeContentHashes, skipRelativePath, null)

    override fun snapshot(
        rootPath: String,
        computeContentHashes: Boolean,
        skipRelativePath: ((String) -> Boolean)?,
        onVisitFolder: ((String) -> Unit)?
    ): List<FsEntry> {
        val tree = treeUri(rootPath)
        // Root flush once (Win File.Exists sees shell creates immediately; SAF needs one nudge).
        SafPrimaryPath.flushListing(
            context, tree, relativePath = "", waitMs = SafPrimaryPath.FLUSH_WAIT_ROOT_MS
        )
        // Win SnapshotFs = Directory.GetFiles AllDirectories + FileInfo.Length.
        // Primary-external maps (live MyNotesFolder): File/Os walk — DocumentsContract×dirs
        // starved Syncing/Force before first Api after 1.0.105 (COLUMN_SIZE alone insufficient).
        val primaryRoot = SafPrimaryPath.tryResolveExisting(tree, "")
        if (primaryRoot != null && (primaryRoot.isDirectory || SafPrimaryPath.listChildNames(primaryRoot).isNotEmpty())) {
            // File/Os walk can hide adb MSC3 files under scoped storage. Union SAF children
            // (tree grant) so ApplyLocal sees fixture files, not folders-only.
            return SafPrimarySnapshot.snapshot(
                primaryRoot,
                computeContentHashes,
                skipRelativePath,
                onVisitFolder
            ) { dir ->
                val rel = dir.relativeTo(primaryRoot).invariantSeparatorsPath
                    .takeIf { it != "." }
                    .orEmpty()
                SafPrimaryPath.flushListing(
                    context, tree, rel, waitMs = SafPrimaryPath.FLUSH_WAIT_NESTED_MS
                )
                val parentId = if (rel.isEmpty()) {
                    SafTreeLister.treeDocumentId(tree)
                } else {
                    NotesTreeBuilder.folderDocumentId(tree, rel)
                }
                SafTreeLister.listChildren(context, tree, parentId).map { it.name }
            }
        }
        // Non-primary / opaque SAF trees: DocumentsContract single-pass + File merge fallback.
        val folderSizes = linkedMapOf<String, Long>()
        val folderLastWrites = linkedMapOf<String, java.time.Instant?>()
        val files = mutableListOf<FsEntry>()
        fun rememberFolder(rel: String) {
            if (rel.isNotEmpty()) folderSizes.putIfAbsent(rel, 0L)
        }
        fun rollSizeIntoAncestors(fileRel: String, size: Long) {
            var parent = PathUtil.parentOf(fileRel)
            while (parent.isNotEmpty()) {
                if (skipRelativePath?.invoke(parent) == true) break
                folderSizes[parent] = (folderSizes[parent] ?: 0L) + size
                parent = PathUtil.parentOf(parent)
            }
        }
        fun walk(folderDocId: String, rel: String) {
            if (rel.isNotEmpty() && skipRelativePath?.invoke(rel) == true) return
            onVisitFolder?.invoke(rel)
            val entries = SafTreeLister.listChildren(context, tree, folderDocId)
            val seenNames = entries.map { it.name.lowercase() }.toMutableSet()
            // OEM leaf bug: children query may omit files — probe index.html explicitly.
            val hasIndexListed = entries.any {
                !it.isDirectory && (
                    it.name.equals("index.html", true) || it.name.equals("index.htm", true)
                )
            }
            if (!hasIndexListed) {
                SafTreeLister.findIndexHtmlByGuess(context, tree, folderDocId)?.let { indexUri ->
                    val name = "index.html"
                    val childRel = if (rel.isEmpty()) name.lowercase() else "$rel/${name.lowercase()}"
                    if (skipRelativePath?.invoke(childRel) != true) {
                        val len = uriByteLength(indexUri, tree, childRel)
                        val hash = if (computeContentHashes) uriContentHash(indexUri, tree, childRel) else ""
                        files.add(FsEntry(childRel, false, len, hash, lastWriteOfEpoch(null)))
                        rollSizeIntoAncestors(childRel, len)
                    }
                    seenNames.add(name)
                }
            }
            for (child in entries) {
                val childRel = if (rel.isEmpty()) child.name.lowercase() else "$rel/${child.name.lowercase()}"
                if (skipRelativePath?.invoke(childRel) == true) continue
                val lastWrite = lastWriteOfEpoch(child.lastModifiedEpochMs)
                if (child.isDirectory) {
                    rememberFolder(childRel)
                    folderLastWrites[childRel] = lastWrite
                    walk(child.documentId, childRel)
                } else {
                    // Size-only: COLUMN_SIZE / File.length — never open stream per file (Win FileInfo).
                    val len = uriByteLength(child.uri, tree, childRel, child.sizeBytes)
                    val hash = if (computeContentHashes) {
                        uriContentHash(child.uri, tree, childRel)
                    } else {
                        ""
                    }
                    files.add(FsEntry(childRel, false, len, hash, lastWrite))
                    rollSizeIntoAncestors(childRel, len)
                }
            }
            // Shell/MediaProvider creates under primary: can lag DocumentsContract — merge File kids
            // so ApplyLocal sees adb mkdir fixtures (Win File.Exists parity).
            mergePrimaryFileChildren(
                tree, rel, seenNames, files, folderSizes, computeContentHashes,
                ::rollSizeIntoAncestors, skipRelativePath
            )
        }
        walk(SafTreeLister.treeDocumentId(tree), "")
        val out = ArrayList<FsEntry>(files.size + folderSizes.size)
        out.addAll(files)
        for ((rel, size) in folderSizes) {
            out.add(FsEntry(rel, true, size, lastWrite = folderLastWrites[rel]))
        }
        return out
    }

    private fun lastWriteOfEpoch(ms: Long?): java.time.Instant? =
        ms?.takeIf { it > 0L }?.let { java.time.Instant.ofEpochMilli(it) }

    /**
     * Append primary-tree children missing from DocumentsContract listing.
     * Uses [SafPrimaryPath.listChildNames] (File.list / Os.listdir) so scoped-storage null
     * listFiles still surfaces adb mkdir fixtures. Recurses into File-only folders.
     * Folder sizes come from [rollSize] — no recursive sumFilesIo (Win single-pass parity).
     */
    private fun mergePrimaryFileChildren(
        tree: Uri,
        rel: String,
        seenNames: MutableSet<String>,
        files: MutableList<FsEntry>,
        folderSizes: MutableMap<String, Long>,
        computeContentHashes: Boolean,
        rollSize: (String, Long) -> Unit,
        skipRelativePath: ((String) -> Boolean)? = null
    ) {
        if (rel.isNotEmpty() && skipRelativePath?.invoke(rel) == true) return
        val dir = SafPrimaryPath.tryResolveExisting(tree, rel) ?: return
        if (!dir.isDirectory) return
        // Fire-and-forget nested flush — Os.listdir already lists shell creates; awaiting
        // MediaScanner per directory was 1.5s×folders (Force stuck residual after 1.0.103).
        SafPrimaryPath.flushListing(
            context, tree, rel, waitMs = SafPrimaryPath.FLUSH_WAIT_NESTED_MS
        )
        val names = SafPrimaryPath.listChildNames(dir)
        if (names.isEmpty()) return
        for (rawName in names) {
            if (rawName == "." || rawName == "..") continue
            val nameKey = rawName.lowercase()
            if (nameKey in seenNames) continue
            seenNames.add(nameKey)
            val f = File(dir, rawName)
            val childRel = if (rel.isEmpty()) nameKey else "$rel/$nameKey"
            if (skipRelativePath?.invoke(childRel) == true) continue
            // Win GetDirectories/GetFiles — no ghost folder stubs (blocks LocalChange.Removed).
            when (SafPrimaryPath.classifyListedPrimaryChild(f)) {
                SafPrimaryPath.PrimaryChildKind.Directory -> {
                    folderSizes.putIfAbsent(childRel, 0L)
                    mergePrimaryFileChildren(
                        tree, childRel, mutableSetOf(), files, folderSizes,
                        computeContentHashes, rollSize, skipRelativePath
                    )
                }
                SafPrimaryPath.PrimaryChildKind.File -> {
                    val lastWrite = lastWriteOfEpoch(f.lastModified().takeIf { it > 0L })
                    if (computeContentHashes) {
                        val bytes = runCatching { f.readBytes() }.getOrNull()
                        val len = bytes?.size?.toLong() ?: f.length()
                        files.add(
                            FsEntry(
                                childRel,
                                false,
                                len,
                                bytes?.let { ContentHashUtil.sha256Hex(it) } ?: "",
                                lastWrite
                            )
                        )
                        rollSize(childRel, len)
                    } else {
                        val len = f.length()
                        files.add(FsEntry(childRel, false, len, "", lastWrite))
                        rollSize(childRel, len)
                    }
                }
                SafPrimaryPath.PrimaryChildKind.Omit -> {
                    // Omit unlistable names — Win SnapshotFs does not invent stubs.
                }
            }
        }
    }

    override fun listImmediate(rootPath: String, relativePath: String): List<FsEntry> {
        return try {
            listImmediateOrThrow(rootPath, relativePath)
        } catch (e: Exception) {
            // NFR-SYNC-1: missing path soft-fails empty kids. EACCES stays SLK1 lock class.
            if (!SyncMissingLocalPath.isMissing(e)) throw e
            android.util.Log.w("ProtoLinkNotes", "listImmediate soft-fail $relativePath: ${e.message}")
            emptyList()
        }
    }

    private fun listImmediateOrThrow(rootPath: String, relativePath: String): List<FsEntry> {
        val tree = treeUri(rootPath)
        val parentNorm = relativePath.replace('\\', '/').trim('/')
        // Single-dir list: short root-style wait only at mapped root; nested = fire-and-forget.
        val wait = if (parentNorm.isEmpty()) {
            SafPrimaryPath.FLUSH_WAIT_ROOT_MS
        } else {
            SafPrimaryPath.FLUSH_WAIT_NESTED_MS
        }
        SafPrimaryPath.flushListing(context, tree, parentNorm, waitMs = wait)
        val parentId = if (parentNorm.isEmpty()) {
            SafTreeLister.treeDocumentId(tree)
        } else {
            NotesTreeBuilder.folderDocumentId(tree, parentNorm)
        }
        val fromContract = SafTreeLister.listChildren(context, tree, parentId).map { child ->
            val childRel = if (parentNorm.isEmpty()) child.name else "$parentNorm/${child.name}"
            FsEntry(
                relativePath = childRel.replace('\\', '/'),
                isFolder = child.isDirectory,
                sizeBytes = 0L,
                contentHash = ""
            )
        }
        val seen = fromContract.map { PathUtil.nameOf(it.relativePath).lowercase() }.toMutableSet()
        val fromFile = mutableListOf<FsEntry>()
        val dir = SafPrimaryPath.tryResolveExisting(tree, parentNorm)
        if (dir != null && dir.isDirectory) {
            for (rawName in SafPrimaryPath.listChildNames(dir)) {
                if (rawName == "." || rawName == "..") continue
                val key = rawName.lowercase()
                if (key in seen) continue
                seen.add(key)
                val f = File(dir, rawName)
                val kind = SafPrimaryPath.classifyListedPrimaryChild(f)
                if (kind == SafPrimaryPath.PrimaryChildKind.Omit) continue
                val childRel = if (parentNorm.isEmpty()) rawName else "$parentNorm/$rawName"
                fromFile.add(
                    FsEntry(
                        relativePath = childRel.replace('\\', '/'),
                        isFolder = kind == SafPrimaryPath.PrimaryChildKind.Directory,
                        sizeBytes = 0L,
                        contentHash = ""
                    )
                )
            }
        }
        return fromContract + fromFile
    }

    override fun createDirectory(rootPath: String, relativePath: String) {
        val n = relativePath.replace('\\', '/').trim('/')
        if (n.isEmpty()) return
        val tree = treeUri(rootPath)
        // Win Directory.CreateDirectory: primary File path first so ApplyLocal SnapshotFs sees
        // the folder in the same Sync pass (DocumentsContract-only create lagged File/Os →
        // Omit → false LocalChange.Removed / DOWNLOAD_API_ONLY_NOT_ON_SAF after 1.0.112).
        val primaryFull = SafPrimaryPath.tryResolve(tree, n)
        if (primaryFull != null && !primaryFull.isDirectory) {
            primaryFull.mkdirs()
        }
        var curId = SafTreeLister.treeDocumentId(tree)
        var built = ""
        for (part in n.split('/').filter { it.isNotEmpty() }) {
            built = if (built.isEmpty()) part else "$built/$part"
            val partFile = SafPrimaryPath.tryResolve(tree, built)
            if (partFile != null && !partFile.isDirectory) partFile.mkdirs()
            val fileOk = partFile?.isDirectory == true
            // Win CreateDirectory does not list the parent on every segment. Tip 1.0.114 always
            // listChildren-first starved ApplyRemote under wide Agents parents (sticky Syncing).
            // Guess-first when File confirms (or non-primary); listChildren only on miss.
            // Trust DocumentFile.exists only with File confirm — stale MediaProvider ids after
            // shell rm / File-only mkdirs skipped createDocument (1.0.113 DOWNLOAD residual).
            val guessed = SafChildResolve.nextChildDocumentId(
                emptyList(),
                part,
                curId
            ) { guessId ->
                val uri = SafTreeLister.documentUri(tree, guessId)
                DocumentFile.fromSingleUri(context, uri)?.exists() == true
            }
            if (guessed != null && (partFile == null || fileOk)) {
                curId = guessed
                continue
            }
            val existing = SafTreeLister.listChildren(context, tree, curId)
                .firstOrNull { it.isDirectory && it.name.equals(part, true) }
            if (existing != null) {
                curId = existing.documentId
                if (partFile != null && !partFile.isDirectory) partFile.mkdirs()
                continue
            }
            val created = DocumentsContract.createDocument(
                context.contentResolver,
                SafTreeLister.documentUri(tree, curId),
                DocumentsContract.Document.MIME_TYPE_DIR,
                part
            )
            if (created != null) {
                curId = DocumentsContract.getDocumentId(created)
                if (partFile != null && !partFile.isDirectory) partFile.mkdirs()
                continue
            }
            // DocumentsContract create failed — File.mkdirs may still have won (primary maps).
            if (fileOk || (partFile != null && partFile.mkdirs() && partFile.isDirectory)) {
                SafPrimaryPath.flushListing(
                    context, tree, built, waitMs = SafPrimaryPath.FLUSH_WAIT_NESTED_MS
                )
                val afterMkdir = SafChildResolve.nextChildDocumentId(
                    emptyList(), part, curId
                ) { guessId ->
                    DocumentFile.fromSingleUri(
                        context, SafTreeLister.documentUri(tree, guessId)
                    )?.exists() == true
                }
                if (afterMkdir != null) {
                    curId = afterMkdir
                    continue
                }
                val afterFlush = SafTreeLister.listChildren(context, tree, curId)
                    .firstOrNull { it.isDirectory && it.name.equals(part, true) }
                if (afterFlush != null) {
                    curId = afterFlush.documentId
                    continue
                }
            }
            error("Cannot create $part")
        }
    }

    override fun writeFile(rootPath: String, relativePath: String, bytes: ByteArray) {
        val parent = PathUtil.parentOf(relativePath)
        if (parent.isNotEmpty()) createDirectory(rootPath, parent)
        val name = PathUtil.nameOf(relativePath)
        val tree = treeUri(rootPath)
        val n = relativePath.replace('\\', '/').trim('/')
        // Win File.WriteAllBytes: primary File first. Tip 1.0.115 still paid DocumentsContract
        // listChildren of the wide map root per ApplyRemote Added — DOWNLOAD fixture never
        // landed under SAF/File while Sync stayed Syncing (1.0.115 reverify FAIL).
        val primary = SafPrimaryPath.tryResolve(tree, n)
        if (primary != null) {
            try {
                SafPrimaryPath.writeBytesOverwrite(
                    primary, bytes, context, tree, n
                )
            } catch (e: Exception) {
                if (SafPrimaryPath.isAlreadyExists(e) &&
                    !SafPrimaryPath.mappedDestUnreadableLock(primary)
                ) {
                    SafPrimaryPath.writeBytesOverwrite(
                        primary, bytes, context, tree, n
                    )
                    SafPrimaryPath.flushListing(
                        context, tree, parent, waitMs = SafPrimaryPath.FLUSH_WAIT_NESTED_MS
                    )
                    return
                }
                if (!SafPrimaryPath.isAccessDenied(e)) throw e
                if (SafPrimaryPath.mappedDestUnreadableLock(primary)) throw e
                if (!SafPrimaryPath.mappedDestPresent(primary)) {
                    // Media-absent dest: rematerialize create; leftover EACCES is not lock.
                    try {
                        SafPrimaryPath.writeBytesOverwrite(
                            primary, bytes, context, tree, n
                        )
                    } catch (missingWrite: Exception) {
                        if (SafPrimaryPath.isAlreadyExists(missingWrite)) {
                            SafPrimaryPath.writeBytesOverwrite(
                                primary, bytes, context, tree, n
                            )
                        } else {
                            if (!SafPrimaryPath.isAccessDenied(missingWrite)) throw missingWrite
                            throw java.io.FileNotFoundException("Missing $relativePath")
                        }
                    }
                    SafPrimaryPath.flushListing(
                        context, tree, parent, waitMs = SafPrimaryPath.FLUSH_WAIT_NESTED_MS
                    )
                    return
                }
                // File.delete rematerialize can leave a MediaProvider-denied dest listed.
                delete(rootPath, relativePath, false)
                SafPrimaryPath.writeBytesOverwrite(
                    primary, bytes, context, tree, n
                )
            }
            SafPrimaryPath.flushListing(
                context, tree, parent, waitMs = SafPrimaryPath.FLUSH_WAIT_NESTED_MS
            )
            return
        }
        val parentId = if (parent.isEmpty()) {
            SafTreeLister.treeDocumentId(tree)
        } else {
            NotesTreeBuilder.folderDocumentId(tree, parent)
        }
        // Non-primary trees: guess-first then listChildren fallback.
        val guessId = SafChildResolve.nextChildDocumentId(
            emptyList(),
            name,
            parentId
        ) { id ->
            val uri = SafTreeLister.documentUri(tree, id)
            DocumentFile.fromSingleUri(context, uri)?.exists() == true
        }
        val existingUri = guessId?.let { SafTreeLister.documentUri(tree, it) }
            ?: SafTreeLister.listChildren(context, tree, parentId)
                .firstOrNull { !it.isDirectory && it.name.equals(name, true) }
                ?.uri
            ?: if (name.equals("index.html", true) || name.equals("index.htm", true)) {
                SafTreeLister.findIndexHtmlByGuess(context, tree, parentId)
            } else {
                null
            }

        val target = existingUri ?: DocumentsContract.createDocument(
            context.contentResolver,
            SafTreeLister.documentUri(tree, parentId),
            mimeForName(name),
            name
        ) ?: error("Cannot create $name")

        context.contentResolver.openOutputStream(target, "wt")!!.use { it.write(bytes) }
    }

    override fun readFile(rootPath: String, relativePath: String): ByteArray {
        val tree = treeUri(rootPath)
        val n = relativePath.replace('\\', '/').trim('/')
        // SAF tree grant first: scoped storage can hide adb MSC3 files from File.readBytes
        // even after Os.listdir / SAF list named them. Guess the document id from the
        // mapped relative path (listing lag). Then File, then parent listChildren.
        if (n.isNotEmpty()) {
            val guess = SafTreeLister.documentUri(
                tree, NotesTreeBuilder.folderDocumentId(tree, n)
            )
            try {
                tryReadMappedBytes {
                    context.contentResolver.openInputStream(guess)?.use { it.readBytes() }
                }?.let { return it }
            } catch (e: Exception) {
                if (!SyncLockedFile.isLocked(e)) throw e
                // MediaProvider can stay EACCES after chmod lift. Readable primary File still wins.
                SafPrimaryPath.tryResolve(tree, n)?.takeIf { it.isFile && it.canRead() }?.let { file ->
                    tryReadMappedBytes { file.readBytes() }?.let { return it }
                }
                throw e
            }
        }
        SafPrimaryPath.tryResolve(tree, n)?.takeIf { !it.isDirectory }?.let { file ->
            tryReadMappedBytes { file.readBytes() }?.let { return it }
        }
        val parent = PathUtil.parentOf(n)
        val name = PathUtil.nameOf(n)
        val parentId = if (parent.isEmpty()) {
            SafTreeLister.treeDocumentId(tree)
        } else {
            NotesTreeBuilder.folderDocumentId(tree, parent)
        }
        val uri = SafTreeLister.listChildren(context, tree, parentId)
            .firstOrNull { !it.isDirectory && it.name.equals(name, true) }
            ?.uri
            ?: if (name.equals("index.html", true) || name.equals("index.htm", true)) {
                SafTreeLister.findIndexHtmlByGuess(context, tree, parentId)
            } else {
                val guess = SafTreeLister.documentUri(tree, "$parentId/$name")
                tryReadMappedBytes {
                    context.contentResolver.openInputStream(guess)?.use { guess }
                }
            }
            ?: find(rootPath, n)?.uri
            ?: error("Missing $relativePath")
        return tryReadMappedBytes {
            context.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
        } ?: error("Missing $relativePath")
    }

    /** Missing-path continues fallbacks. Busy/lock IO throws so SyncEngine can sleep-retry. */
    private fun <T> tryReadMappedBytes(read: () -> T?): T? =
        try {
            read()
        } catch (e: Exception) {
            if (SyncLockedFile.isLocked(e) && !SyncMissingLocalPath.isMissing(e)) throw e
            null
        }

    override fun delete(rootPath: String, relativePath: String, isFolder: Boolean) {
        val tree = treeUri(rootPath)
        val n = relativePath.replace('\\', '/').trim('/')
        if (n.isEmpty()) error("Cannot delete tree root")

        val found = find(rootPath, n)
        if (found != null) {
            val docId = runCatching { DocumentsContract.getDocumentId(found.uri) }.getOrNull()
                ?: NotesTreeBuilder.folderDocumentId(tree, n)
            if (isFolder) {
                deleteDocumentRecursive(tree, docId)
            } else {
                if (!DocumentsContract.deleteDocument(context.contentResolver, found.uri)) {
                    found.delete()
                }
            }
            return
        }
        // File-only child (SAF listing lag): delete via java.io.File.
        val file = SafPrimaryPath.tryResolveExisting(tree, n) ?: return
        if (isFolder) file.deleteRecursively() else file.delete()
    }

    /**
     * Bottom-up delete: children first (OEM [DocumentFile.delete] often leaves nested files),
     * then the folder itself. Also probes guessed index.html when listChildren is blind.
     */
    private fun deleteDocumentRecursive(tree: Uri, documentId: String) {
        val children = SafTreeLister.listChildren(context, tree, documentId)
        for (child in children) {
            if (child.isDirectory) {
                deleteDocumentRecursive(tree, child.documentId)
            } else {
                runCatching {
                    DocumentsContract.deleteDocument(context.contentResolver, child.uri)
                }
            }
        }
        // Leaf OEM quirk: children query may omit index.html — remove by guess before folder.
        SafTreeLister.findIndexHtmlByGuess(context, tree, documentId)?.let { indexUri ->
            runCatching { DocumentsContract.deleteDocument(context.contentResolver, indexUri) }
        }
        val folderUri = SafTreeLister.documentUri(tree, documentId)
        val ok = runCatching {
            DocumentsContract.deleteDocument(context.contentResolver, folderUri)
        }.getOrDefault(false)
        if (!ok) {
            DocumentFile.fromSingleUri(context, folderUri)?.delete()
        }
    }

    override fun move(rootPath: String, fromRelative: String, toRelative: String, isFolder: Boolean) {
        if (isFolder) {
            val from = find(rootPath, fromRelative) ?: return
            createDirectory(rootPath, toRelative)
            copyTree(from, toRelative, rootPath)
            from.delete()
        } else {
            val bytes = readFile(rootPath, fromRelative)
            writeFile(rootPath, toRelative, bytes)
            delete(rootPath, fromRelative, false)
        }
    }

    private fun copyTree(from: DocumentFile, toRel: String, rootPath: String) {
        val tree = treeUri(rootPath)
        val fromId = runCatching { DocumentsContract.getDocumentId(from.uri) }.getOrNull()
            ?: return
        // Never DocumentFile.listFiles — SingleDocumentFile throws UnsupportedOperationException.
        val children = SafTreeLister.listChildren(context, tree, fromId)
            .map { it.name to (it.isDirectory to it.uri) }
        for ((name, pair) in children) {
            val (isDir, uri) = pair
            val dest = PathUtil.join(toRel, name)
            if (isDir) {
                createDirectory(rootPath, dest)
                DocumentFile.fromSingleUri(context, uri)?.let { copyTree(it, dest, rootPath) }
            } else {
                val bytes = context.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
                writeFile(rootPath, dest, bytes)
            }
        }
        // Leaf index omitted from listing
        val listedNames = children.map { it.first.lowercase() }.toSet()
        if ("index.html" !in listedNames && "index.htm" !in listedNames) {
            SafTreeLister.findIndexHtmlByGuess(context, tree, fromId)?.let { indexUri ->
                val bytes = context.contentResolver.openInputStream(indexUri)!!.use { it.readBytes() }
                writeFile(rootPath, PathUtil.join(toRel, "index.html"), bytes)
            }
        }
    }

    override fun exists(rootPath: String, relativePath: String): Boolean =
        runCatching {
            val tree = treeUri(rootPath)
            val n = relativePath.replace('\\', '/').trim('/')
            // Win File.Exists: primary File first, then DocumentFile. Do not openInputStream a
            // guessed document id — stale MediaProvider ids after shell rm false-positive and
            // can hide LocalChange.Removed (LOCAL_DELETE_NOT_REMOTE_DELETE).
            if (SafPrimaryPath.tryResolveExisting(tree, n) != null) return@runCatching true
            // chmod 000: app-uid File.exists is false while the dest is still on media.
            val primary = SafPrimaryPath.tryResolve(tree, n)
            if (primary != null && SafPrimaryPath.mappedDestPresent(primary)) return@runCatching true
            if (primaryListedName(tree, n)) return@runCatching true
            find(rootPath, n) != null
        }.getOrDefault(false)

    override fun fileLengthBytes(rootPath: String, relativePath: String): Long? {
        return try {
            val n = relativePath.replace('\\', '/').trim('/')
            val tree = treeUri(rootPath)
            val primary = SafPrimaryPath.tryResolve(tree, n)
            // Prefer primary File.length (Win FileInfo) before any SAF open.
            if (primary != null && primary.isFile) {
                primary.length()
            } else if (primary != null && SafPrimaryPath.mappedDestUnreadableLock(primary)) {
                throw java.io.FileNotFoundException(
                    "${primary.absolutePath}: open failed: EACCES (Permission denied)"
                )
            } else {
                val found = find(rootPath, n) ?: return null
                if (found.isDirectory) return null
                uriByteLength(found.uri, tree, n)
            }
        } catch (e: Exception) {
            if (SyncLockedFile.isLocked(e)) throw e
            null
        }
    }

    override fun canReadMappedFile(rootPath: String, relativePath: String): Boolean =
        runCatching {
            val tree = treeUri(rootPath)
            val n = relativePath.replace('\\', '/').trim('/')
            val primary = SafPrimaryPath.tryResolve(tree, n) ?: return@runCatching true
            if (primary.isDirectory) return@runCatching true
            if (primary.exists()) return@runCatching primary.canRead()
            // Present but File.exists false is the chmod 000 / FUSE class — not missing.
            !SafPrimaryPath.mappedDestPresent(primary)
        }.getOrDefault(true)

    /** Parent Os.listdir still names a chmod 000 child when File.exists is false. */
    private fun primaryListedName(tree: android.net.Uri, relativePath: String): Boolean {
        val file = SafPrimaryPath.tryResolve(tree, relativePath) ?: return false
        val parent = file.parentFile ?: return false
        val want = file.name
        return SafPrimaryPath.listChildNames(parent).any { it.equals(want, ignoreCase = true) }
    }

    private fun mimeForName(name: String): String = when {
        name.endsWith(".html", true) || name.endsWith(".htm", true) -> "text/html"
        name.endsWith(".md", true) -> "text/markdown"
        name.endsWith(".txt", true) -> "text/plain"
        else -> "application/octet-stream"
    }
}

