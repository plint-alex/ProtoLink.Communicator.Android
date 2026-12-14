package ru.protolink.communicator.util

/**
 * QDN1 / CIP2 / FPI2 — facts-only body for Quick store Info dialog.
 * No Open/Download/Share/Map/Cancel/Retry actions belong here.
 * Order: Presence, Sync, Contents, Size, Synced mapping, Id (secondary), Note.
 */
object CloudItemInfoFacts {
    data class Snapshot(
        val title: String,
        val presenceLabel: String? = null,
        val syncLabel: String? = null,
        val idText: String? = null,
        val childCountText: String? = null,
        val sizeText: String? = null,
        val mappingPath: String? = null,
        val shareHint: String? = null
    )

    data class Row(val label: String, val value: String)

    fun rows(snapshot: Snapshot): List<Row> {
        val out = ArrayList<Row>(7)
        snapshot.presenceLabel?.trim()?.takeIf { it.isNotEmpty() }
            ?.let { out.add(Row("Presence", it)) }
        snapshot.syncLabel?.trim()?.takeIf { it.isNotEmpty() }?.let { out.add(Row("Sync", it)) }
        snapshot.childCountText?.trim()?.takeIf { it.isNotEmpty() }
            ?.let { out.add(Row("Contents", it)) }
        snapshot.sizeText?.trim()?.takeIf { it.isNotEmpty() }?.let { out.add(Row("Size", it)) }
        snapshot.mappingPath?.trim()?.takeIf { it.isNotEmpty() }
            ?.let { out.add(Row("Synced mapping", it)) }
        snapshot.idText?.trim()?.takeIf { it.isNotEmpty() }?.let { out.add(Row("Id", it)) }
        snapshot.shareHint?.trim()?.takeIf { it.isNotEmpty() }?.let { out.add(Row("Note", it)) }
        return out
    }
}
