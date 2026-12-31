package ru.protolink.communicator.sync.engine

import ru.protolink.communicator.sync.model.SyncMapping
import java.io.File
import java.time.Instant

enum class MappedSyncByteDirection {
    None,
    Download,
    Upload
}

enum class MappedSyncPipelineStep {
    LocalStore,
    CloudMeta,
    FileBytes
}

data class MappedSyncLiveStatus(
    val folderName: String,
    val step: MappedSyncPipelineStep,
    val fileName: String? = null,
    val direction: MappedSyncByteDirection = MappedSyncByteDirection.None,
    val relativePath: String = "",
    val lockedFileName: String? = null
)

/** SPS1 / AT-LFB1-7: mapped Sync live line. Lines start with Syncing so Cancel stays available. */
object MappedSyncStatusFormat {
    fun folderLabel(mapping: SyncMapping): String {
        if (mapping.cloudFolderName.isNotBlank()) return mapping.cloudFolderName.trim()
        val path = mapping.localRootPath.trimEnd('/', '\\')
        val slash = path.lastIndexOf('/')
        val back = path.lastIndexOf('\\')
        val name = path.substring(maxOf(slash, back) + 1)
        return name.ifBlank { "folder" }
    }

    fun stepLabel(step: MappedSyncPipelineStep): String = when (step) {
        MappedSyncPipelineStep.LocalStore -> "local"
        MappedSyncPipelineStep.CloudMeta -> "cloud meta"
        MappedSyncPipelineStep.FileBytes -> "file bytes"
    }

    fun directionLabel(direction: MappedSyncByteDirection): String = when (direction) {
        MappedSyncByteDirection.Download -> "download"
        MappedSyncByteDirection.Upload -> "upload"
        MappedSyncByteDirection.None -> ""
    }

    fun displayRelativePath(relativePath: String?): String {
        if (relativePath.isNullOrBlank()) return ""
        return relativePath.replace('\\', '/').trim('/')
    }

    fun formatStatus(live: MappedSyncLiveStatus): String {
        val folder = live.folderName.trim().ifBlank { "folder" }
        val step = stepLabel(live.step)
        val rel = displayRelativePath(live.relativePath)
        val nested = if (rel.isEmpty()) folder else "$folder · $rel"
        val base = if (live.step == MappedSyncPipelineStep.FileBytes &&
            live.direction != MappedSyncByteDirection.None &&
            !live.fileName.isNullOrBlank()
        ) {
            "Syncing $nested · $step · ${directionLabel(live.direction)} · ${live.fileName.trim()}"
        } else {
            "Syncing $nested · $step"
        }
        val locked = live.lockedFileName?.trim().orEmpty()
        return if (locked.isEmpty()) base else "$base · locked · $locked"
    }
}

/**
 * SPS1 / LDS1: sidecar live mapped-Sync status. Do not rewrite sync-meta JSON on folder ticks.
 */
class MappedSyncLiveStatusStore(dir: File) {
    private val file = File(dir, FILE_NAME)
    private val gate = Any()
    private var lastStatusText = ""

    fun write(live: MappedSyncLiveStatus) {
        val statusText = MappedSyncStatusFormat.formatStatus(live)
        synchronized(gate) {
            if (statusText == lastStatusText && file.isFile) return
            lastStatusText = statusText
            val json = buildString {
                append("{\"statusText\":\"").append(escape(statusText))
                append("\",\"folderName\":\"").append(escape(live.folderName))
                append("\",\"relativePath\":\"")
                    .append(escape(MappedSyncStatusFormat.displayRelativePath(live.relativePath)))
                append("\",\"step\":\"").append(live.step.name)
                append("\",\"fileName\":")
                if (live.fileName == null) append("null") else {
                    append("\"").append(escape(live.fileName)).append("\"")
                }
                append(",\"direction\":\"").append(live.direction.name)
                append("\",\"updatedUtc\":\"").append(Instant.now().toString()).append("\"}")
            }
            val tmp = File(file.path + ".tmp")
            tmp.writeText(json)
            if (file.exists()) file.delete()
            tmp.renameTo(file)
        }
    }

    fun readStatusText(): String? {
        synchronized(gate) {
            if (!file.isFile) return lastStatusText.ifBlank { null }
            return try {
                val text = file.readText()
                val match = STATUS_TEXT.find(text)
                val value = match?.groupValues?.get(1)?.let { unescape(it) }
                if (!value.isNullOrBlank()) lastStatusText = value
                value?.ifBlank { null } ?: lastStatusText.ifBlank { null }
            } catch (_: Exception) {
                lastStatusText.ifBlank { null }
            }
        }
    }

    companion object {
        const val FILE_NAME = "mapped-sync-live-status.json"
        private val STATUS_TEXT = Regex("\"statusText\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"")

        private fun escape(s: String): String =
            s.replace("\\", "\\\\").replace("\"", "\\\"")

        private fun unescape(s: String): String =
            s.replace("\\\"", "\"").replace("\\\\", "\\")
    }
}
