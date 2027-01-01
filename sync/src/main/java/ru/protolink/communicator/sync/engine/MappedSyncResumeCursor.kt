package ru.protolink.communicator.sync.engine

import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** SRC1 per-mapping pass cursor. Sidecar, not Room meta. */
data class MappedSyncResumeCursor(
    val mappingId: String,
    var step: MappedSyncPipelineStep = MappedSyncPipelineStep.CloudMeta,
    var relativePath: String = "",
    var item: String = "",
    val settledFolders: MutableList<String> = mutableListOf(),
    val settledItems: MutableList<String> = mutableListOf(),
    var complete: Boolean = false
) {
    fun copyDeep(): MappedSyncResumeCursor = copy(
        settledFolders = settledFolders.toMutableList(),
        settledItems = settledItems.toMutableList()
    )
}

/**
 * SRC1: persist unfinished mapped-root cursors in [FILE_NAME].
 * Complete roots are removed so a later pass may from-start.
 */
class MappedSyncResumeCursorStore private constructor(
    private val file: File?
) {
    private val gate = Any()
    private val memory = ConcurrentHashMap<String, MappedSyncResumeCursor>()
    private var loaded = file == null

    fun tryGetUnsettled(mappingId: String): MappedSyncResumeCursor? {
        ensureLoaded()
        synchronized(gate) {
            val cursor = memory[mappingId] ?: return null
            if (cursor.complete) return null
            return cursor.copyDeep()
        }
    }

    fun isUnsettled(mappingId: String): Boolean = tryGetUnsettled(mappingId) != null

    fun save(cursor: MappedSyncResumeCursor) {
        require(cursor.mappingId.isNotBlank()) { "mappingId is required" }
        ensureLoaded()
        synchronized(gate) {
            memory[cursor.mappingId] = cursor.copyDeep()
            writeUnlocked()
        }
    }

    fun clear(mappingId: String) {
        ensureLoaded()
        synchronized(gate) {
            if (memory.remove(mappingId) == null) return
            writeUnlocked()
        }
    }

    fun flush() {
        ensureLoaded()
        synchronized(gate) { writeUnlocked() }
    }

    private fun ensureLoaded() {
        if (loaded) return
        synchronized(gate) {
            if (loaded) return
            memory.clear()
            memory.putAll(readUnlocked())
            loaded = true
        }
    }

    private fun readUnlocked(): Map<String, MappedSyncResumeCursor> {
        val target = file ?: return emptyMap()
        if (!target.isFile) return emptyMap()
        return try {
            parseStore(target.readText())
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun writeUnlocked() {
        val target = file ?: return
        target.parentFile?.mkdirs()
        val tmp = File(target.path + ".tmp")
        tmp.writeText(serializeStore(memory))
        if (target.exists()) target.delete()
        tmp.renameTo(target)
    }

    companion object {
        const val FILE_NAME = "mapped-sync-resume-cursor.json"

        fun memory(): MappedSyncResumeCursorStore = MappedSyncResumeCursorStore(null)

        fun forDir(dir: File): MappedSyncResumeCursorStore =
            MappedSyncResumeCursorStore(File(dir, FILE_NAME))

        internal fun serializeStore(byId: Map<String, MappedSyncResumeCursor>): String {
            val body = byId.entries.joinToString(",") { (id, c) ->
                "\"${esc(id)}\":${serializeCursor(c)}"
            }
            return "{$body}"
        }

        internal fun parseStore(json: String): Map<String, MappedSyncResumeCursor> {
            val out = linkedMapOf<String, MappedSyncResumeCursor>()
            val trimmed = json.trim()
            if (trimmed.length < 2 || trimmed[0] != '{') return out
            var i = 1
            while (i < trimmed.length) {
                while (i < trimmed.length && (trimmed[i] == ',' || trimmed[i].isWhitespace() || trimmed[i] == '}')) {
                    if (trimmed[i] == '}') return out
                    i++
                }
                if (i >= trimmed.length) break
                if (trimmed[i] != '"') break
                val keyEnd = nextQuote(trimmed, i + 1)
                val id = unesc(trimmed.substring(i + 1, keyEnd))
                i = trimmed.indexOf('{', keyEnd)
                if (i < 0) break
                val objEnd = matchingBrace(trimmed, i)
                out[id] = parseCursor(id, trimmed.substring(i, objEnd + 1))
                i = objEnd + 1
            }
            return out
        }

        private fun serializeCursor(c: MappedSyncResumeCursor): String = buildString {
            append("{\"mappingId\":\"").append(esc(c.mappingId))
            append("\",\"step\":\"").append(c.step.name)
            append("\",\"relativePath\":\"").append(esc(c.relativePath))
            append("\",\"item\":\"").append(esc(c.item))
            append("\",\"settledFolders\":").append(serializeList(c.settledFolders))
            append(",\"settledItems\":").append(serializeList(c.settledItems))
            append(",\"complete\":").append(c.complete)
            append('}')
        }

        private fun serializeList(values: List<String>): String =
            values.joinToString(",", "[", "]") { "\"${esc(it)}\"" }

        private fun parseCursor(fallbackId: String, obj: String): MappedSyncResumeCursor {
            val mappingId = field(obj, "mappingId").ifBlank { fallbackId }
            val step = runCatching {
                MappedSyncPipelineStep.valueOf(field(obj, "step"))
            }.getOrDefault(MappedSyncPipelineStep.CloudMeta)
            return MappedSyncResumeCursor(
                mappingId = mappingId,
                step = step,
                relativePath = field(obj, "relativePath"),
                item = field(obj, "item"),
                settledFolders = listField(obj, "settledFolders").toMutableList(),
                settledItems = listField(obj, "settledItems").toMutableList(),
                complete = obj.contains("\"complete\":true")
            )
        }

        private fun field(obj: String, name: String): String {
            val key = "\"$name\":\""
            val start = obj.indexOf(key)
            if (start < 0) return ""
            val from = start + key.length
            val end = nextQuote(obj, from)
            return unesc(obj.substring(from, end))
        }

        private fun listField(obj: String, name: String): List<String> {
            val key = "\"$name\":["
            val start = obj.indexOf(key)
            if (start < 0) return emptyList()
            val from = start + key.length
            val end = obj.indexOf(']', from)
            if (end < 0) return emptyList()
            val body = obj.substring(from, end).trim()
            if (body.isEmpty()) return emptyList()
            val out = mutableListOf<String>()
            var i = 0
            while (i < body.length) {
                val q = body.indexOf('"', i)
                if (q < 0) break
                val q2 = nextQuote(body, q + 1)
                out += unesc(body.substring(q + 1, q2))
                i = q2 + 1
            }
            return out
        }

        private fun nextQuote(s: String, from: Int): Int {
            var i = from
            while (i < s.length) {
                if (s[i] == '\\') {
                    i += 2
                    continue
                }
                if (s[i] == '"') return i
                i++
            }
            return s.length
        }

        private fun matchingBrace(s: String, open: Int): Int {
            var depth = 0
            var i = open
            var inStr = false
            while (i < s.length) {
                val ch = s[i]
                if (inStr) {
                    if (ch == '\\') i += 2 else {
                        if (ch == '"') inStr = false
                        i++
                    }
                    continue
                }
                when (ch) {
                    '"' -> inStr = true
                    '{' -> depth++
                    '}' -> {
                        depth--
                        if (depth == 0) return i
                    }
                }
                i++
            }
            return s.lastIndex
        }

        private fun esc(s: String): String =
            s.replace("\\", "\\\\").replace("\"", "\\\"")

        private fun unesc(s: String): String =
            s.replace("\\\"", "\"").replace("\\\\", "\\")
    }
}

/** In-flight mapped-root cursor session used by [SyncEngine]. */
internal class MappedSyncResumeSession(
    val store: MappedSyncResumeCursorStore
) {
    var active: MappedSyncResumeCursor? = null
        private set

    fun flush() {
        val cursor = active
        if (cursor == null || cursor.complete) {
            store.flush()
            return
        }
        store.save(cursor)
    }

    fun begin(mappingId: String) {
        val existing = store.tryGetUnsettled(mappingId)
        if (existing != null) {
            active = existing
            return
        }
        active = MappedSyncResumeCursor(mappingId = mappingId, complete = false)
        persist()
    }

    fun resumeSkipsCloudWalk(): Boolean {
        val cursor = active ?: return false
        return !cursor.complete && cursor.step.ordinal > MappedSyncPipelineStep.CloudMeta.ordinal
    }

    /** FileBytes resume after apply started: do not rewind to LocalStore from the map root. */
    fun resumeSkipsLocalInventory(): Boolean {
        val cursor = active ?: return false
        if (cursor.complete) return false
        if (cursor.step != MappedSyncPipelineStep.FileBytes) return false
        return cursor.item.isNotEmpty() || cursor.settledItems.isNotEmpty()
    }

    fun owns(mappingId: String): Boolean = active?.mappingId == mappingId

    fun persist() {
        val cursor = active ?: return
        store.save(cursor)
    }

    fun setStep(step: MappedSyncPipelineStep, relativePath: String? = null, item: String? = null) {
        val cursor = active ?: return
        cursor.step = step
        if (relativePath != null) cursor.relativePath = PathUtil.normalize(relativePath)
        if (item != null) cursor.item = PathUtil.normalize(item)
        persist()
    }

    fun markWalkFolderEntered(mappingId: String, relativeParent: String) {
        if (!owns(mappingId)) return
        val cursor = active ?: return
        cursor.step = MappedSyncPipelineStep.CloudMeta
        cursor.relativePath = PathUtil.normalize(relativeParent)
        persist()
    }

    fun markWalkFolderSettled(mappingId: String, relativeParent: String) {
        if (!owns(mappingId)) return
        val cursor = active ?: return
        val path = PathUtil.normalize(relativeParent)
        if (path !in cursor.settledFolders) cursor.settledFolders.add(path)
        persist()
    }

    fun shouldSkipSettledWalkFolder(mappingId: String, relativeParent: String): Boolean {
        if (!owns(mappingId)) return false
        val cursor = active ?: return false
        if (cursor.complete) return false
        if (cursor.step.ordinal < MappedSyncPipelineStep.CloudMeta.ordinal) return false
        val path = PathUtil.normalize(relativeParent)
        if (path !in cursor.settledFolders) return false
        val interrupted = PathUtil.normalize(cursor.relativePath)
        return path != interrupted
    }

    fun shouldSkipSettledItem(mappingId: String, relativePath: String): Boolean {
        if (!owns(mappingId)) return false
        val cursor = active ?: return false
        if (cursor.complete) return false
        if (cursor.step != MappedSyncPipelineStep.FileBytes) return false
        return PathUtil.normalize(relativePath) in cursor.settledItems
    }

    fun markItemEntered(mappingId: String, relativePath: String) {
        if (!owns(mappingId)) return
        val cursor = active ?: return
        val path = PathUtil.normalize(relativePath)
        cursor.step = MappedSyncPipelineStep.FileBytes
        cursor.item = path
        cursor.relativePath = PathUtil.parentOf(path)
        persist()
    }

    fun markFileBytesRelativePath(mappingId: String, relativePath: String) {
        if (!owns(mappingId)) return
        val cursor = active ?: return
        cursor.step = MappedSyncPipelineStep.FileBytes
        cursor.relativePath = PathUtil.normalize(relativePath)
        dropItemIfOffRelativePath(cursor)
        persist()
    }

    fun dropGonePaths(belongs: (String) -> Boolean) {
        val cursor = active ?: return
        if (cursor.complete) return
        var changed = false
        if (cursor.relativePath.isNotEmpty() && !belongs(cursor.relativePath)) {
            cursor.relativePath =
                if (cursor.item.isNotEmpty() && belongs(cursor.item)) PathUtil.parentOf(cursor.item) else ""
            if (cursor.relativePath.isNotEmpty() && !belongs(cursor.relativePath)) {
                cursor.relativePath = ""
            }
            changed = true
        }
        if (cursor.item.isNotEmpty() && !belongs(cursor.item)) {
            cursor.item = ""
            changed = true
        }
        val keptFolders = cursor.settledFolders.filter { it.isEmpty() || belongs(it) }
        if (keptFolders.size != cursor.settledFolders.size) {
            cursor.settledFolders.clear()
            cursor.settledFolders.addAll(keptFolders)
            changed = true
        }
        val keptItems = cursor.settledItems.filter { belongs(it) }
        if (keptItems.size != cursor.settledItems.size) {
            cursor.settledItems.clear()
            cursor.settledItems.addAll(keptItems)
            changed = true
        }
        if (dropItemIfOffRelativePath(cursor)) changed = true
        if (changed) persist()
    }

    /** FileBytes item must stay under that mapping's current relativePath. */
    private fun dropItemIfOffRelativePath(cursor: MappedSyncResumeCursor): Boolean {
        if (cursor.item.isEmpty()) return false
        if (itemUnderRelativePath(cursor.item, cursor.relativePath)) return false
        cursor.item = ""
        return true
    }

    private fun itemUnderRelativePath(item: String, relativePath: String): Boolean {
        val path = PathUtil.normalize(item)
        val parent = PathUtil.normalize(relativePath)
        if (path.isEmpty() || parent.isEmpty()) return true
        return path == parent || path.startsWith("$parent/")
    }

    fun markItemSettled(mappingId: String, relativePath: String) {
        if (!owns(mappingId)) return
        val cursor = active ?: return
        val path = PathUtil.normalize(relativePath)
        if (path.isEmpty()) return
        if (path !in cursor.settledItems) cursor.settledItems.add(path)
        persist()
    }

    fun markComplete() {
        val cursor = active ?: return
        cursor.complete = true
        persist()
    }

    fun markIncomplete() {
        val cursor = active ?: return
        cursor.complete = false
        persist()
    }

    fun complete(mappingId: String) {
        store.clear(mappingId)
        if (active?.mappingId == mappingId) active = null
    }

    fun isUnsettled(mappingId: String): Boolean = store.isUnsettled(mappingId)
}
