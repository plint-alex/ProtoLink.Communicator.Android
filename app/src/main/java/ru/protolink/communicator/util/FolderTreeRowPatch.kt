package ru.protolink.communicator.util

/**
 * FTI1 / AT-FTI1-2: patch a painted Folders tree by id. Unchanged ids keep their
 * existing row instance; only insert / remove / move / change changed children.
 */
object FolderTreeRowPatch {
    fun <T> reconcileById(
        painted: List<T>,
        next: List<T>,
        idOf: (T) -> String
    ): List<T> {
        if (painted.isEmpty()) return next
        if (next.isEmpty()) return emptyList()

        val paintedById = LinkedHashMap<String, T>(painted.size)
        for (row in painted) {
            paintedById.putIfAbsent(idOf(row).lowercase(), row)
        }

        val result = ArrayList<T>(next.size)
        var sameInstances = painted.size == next.size
        next.forEachIndexed { i, incoming ->
            val kept = paintedById[idOf(incoming).lowercase()]
            val row = when {
                kept == null -> incoming
                kept == incoming -> kept
                else -> incoming
            }
            result.add(row)
            if (sameInstances && painted[i] !== row) {
                sameInstances = false
            }
        }
        if (sameInstances) return painted
        return result
    }
}
