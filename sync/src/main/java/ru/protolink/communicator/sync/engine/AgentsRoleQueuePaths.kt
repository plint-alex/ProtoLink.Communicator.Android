package ru.protolink.communicator.sync.engine

/**
 * MSC3 (2026-12-18): mapped Sync / AutoPush / Force Upload upload every local path
 * including Agents roles descendants and inbox/outbox. Upload skip is not a lasting rule.
 * Force-prune wipe protect stays: empty/stub inventory must not delete local Agents.
 * Force Download may still skip mkdir of task/ask shells (throughput).
 *
 * Incident 2026-12-04: Soft Ready / empty stub inventory wiped AgentsRoot — Force prune protects
 * the entire Agents tree (isUnderAgentsTree), and the whole roles tree matches Win.
 */
object AgentsRoleQueuePaths {
    /** Open queues AgentTeam mutates live + done (Force throughput — evidence BFS unbounded). */
    private val forceExcludedQueues = setOf("todo", "progress", "hold", "done")

    /** Structural human mailboxes under Agents (ADR inbox-outbox-todo-done-only). */
    private val mailboxRoots = setOf("inbox", "outbox")

    /** Only todo+done under inbox/outbox — no progress/hold. */
    private val mailboxExcludedQueues = setOf("todo", "done")

    fun matchesOpenQueueOrAgentsRolesAncestor(relativePath: String): Boolean {
        val parts = PathUtil.normalize(relativePath)
            .split('/')
            .filter { it.isNotEmpty() }
        var i = 0
        while (i < parts.size) {
            if (!parts[i].equals("Agents", ignoreCase = true)) {
                i++
                continue
            }
            if (i + 1 >= parts.size) return true

            if (parts[i + 1].equals("roles", ignoreCase = true)) {
                // Agents/roles and ALL descendants (queues, instructions, _shared) — Win parity.
                return true
            }

            if (parts[i + 1].lowercase() in mailboxRoots) {
                if (i + 2 >= parts.size) return true
                return parts[i + 2].lowercase() in mailboxExcludedQueues
            }

            i++
        }
        return false
    }

    /**
     * True when [relativePath] is under any `Agents` segment (including non-queue
     * Agents/docs trees). Sync Walk stops BFS at the Agents folder itself
     * ([matchesOpenQueueOrAgentsRolesAncestor]); warm meta under docs/architecture/output
     * then looks remote-Removed. Tip 1.0.115 only prune-protected queue paths → SAF
     * recursive delete storm before ApplyRemote Added (DOWNLOAD residual + sticky Syncing).
     */
    fun isUnderAgentsTree(relativePath: String): Boolean {
        val parts = PathUtil.normalize(relativePath)
            .split('/')
            .filter { it.isNotEmpty() }
        return parts.any { it.equals("Agents", ignoreCase = true) }
    }

    /**
     * Task/ask shell under a role queue or mailbox queue
     * (`…/roles/<role>/todo|progress|hold|done/<leaf>`,
     * `…/inbox|outbox/todo|done/<leaf>`). Descendants return false.
     */
    fun tryParseQueueTaskFolder(relativePath: String): QueueTaskFolder? {
        val parts = PathUtil.normalize(relativePath)
            .split('/')
            .filter { it.isNotEmpty() }
        for (i in parts.indices) {
            if (!parts[i].equals("Agents", ignoreCase = true)) continue
            if (i + 4 < parts.size &&
                parts[i + 1].equals("roles", ignoreCase = true) &&
                parts[i + 3].lowercase() in forceExcludedQueues &&
                parts.size == i + 5
            ) {
                return QueueTaskFolder("roles/${parts[i + 2]}", parts[i + 3], parts[i + 4])
            }
            if (i + 3 < parts.size &&
                parts[i + 1].lowercase() in mailboxRoots &&
                parts[i + 2].lowercase() in mailboxExcludedQueues &&
                parts.size == i + 4
            ) {
                return QueueTaskFolder(parts[i + 1], parts[i + 2], parts[i + 3])
            }
        }
        return null
    }

    fun sameQueueTaskLeaf(leftPath: String, rightPath: String): Boolean {
        val left = tryParseQueueTaskFolder(leftPath) ?: return false
        val right = tryParseQueueTaskFolder(rightPath) ?: return false
        return left.scopeKey == right.scopeKey && left.leaf == right.leaf
    }

    /**
     * Local queue move: the same task/ask leaf already exists under a sibling queue.
     * Ordinary Sync must not rematerialize the old Cloud queue path.
     */
    fun localSiblingQueueLeafExists(
        relativePath: String,
        siblingExists: (String) -> Boolean
    ): Boolean {
        val prefix = queueTaskPrefix(relativePath) ?: return false
        val queues =
            if (prefix.scopeKey.startsWith("roles/")) forceExcludedQueues
            else mailboxExcludedQueues
        for (queue in queues) {
            val sibling = replaceQueueInPrefix(prefix.prefix, queue)
            if (sibling == prefix.prefix) continue
            if (siblingExists(sibling)) return true
        }
        return false
    }

    data class QueueTaskFolder(val scopeKey: String, val queue: String, val leaf: String)
    private data class QueueTaskPrefix(val prefix: String, val scopeKey: String, val leaf: String)

    private fun queueTaskPrefix(relativePath: String): QueueTaskPrefix? {
        val parts = PathUtil.normalize(relativePath)
            .split('/')
            .filter { it.isNotEmpty() }
        for (i in parts.indices) {
            if (!parts[i].equals("Agents", ignoreCase = true)) continue
            if (i + 4 < parts.size &&
                parts[i + 1].equals("roles", ignoreCase = true) &&
                parts[i + 3].lowercase() in forceExcludedQueues
            ) {
                return QueueTaskPrefix(
                    parts.take(i + 5).joinToString("/"),
                    "roles/${parts[i + 2]}",
                    parts[i + 4]
                )
            }
            if (i + 3 < parts.size &&
                parts[i + 1].lowercase() in mailboxRoots &&
                parts[i + 2].lowercase() in mailboxExcludedQueues
            ) {
                return QueueTaskPrefix(
                    parts.take(i + 4).joinToString("/"),
                    parts[i + 1],
                    parts[i + 3]
                )
            }
        }
        return null
    }

    private fun replaceQueueInPrefix(prefix: String, newQueue: String): String {
        val parts = prefix.split('/').filter { it.isNotEmpty() }.toMutableList()
        if (parts.size < 2) return prefix
        parts[parts.lastIndex - 1] = newQueue
        return parts.joinToString("/")
    }

    /**
     * MSC3: ordinary Sync / AutoPush / Force Upload do not skip mapped paths.
     * Matcher kept so tests and leftover callers can assert upload-skip is off.
     */
    @Suppress("UNUSED_PARAMETER")
    fun shouldSkipLocalPush(relativePath: String): Boolean = false

    /**
     * Skip mkdir-only Force materialize for task/ask shells under role or mailbox queues
     * (`…/Agents/roles/<role>/todo|…/<task>`, `…/Agents/inbox|outbox/todo|done/<ask>`).
     */
    fun shouldSkipFolderMaterialize(relativePath: String): Boolean {
        val parts = PathUtil.normalize(relativePath)
            .split('/')
            .filter { it.isNotEmpty() }
        var i = 0
        while (i < parts.size) {
            if (!parts[i].equals("Agents", ignoreCase = true)) {
                i++
                continue
            }
            if (i + 1 >= parts.size) {
                i++
                continue
            }

            if (parts[i + 1].equals("roles", ignoreCase = true)) {
                if (i + 3 >= parts.size) return false
                if (parts[i + 3].lowercase() !in forceExcludedQueues) return false
                return parts.size >= i + 5
            }

            if (parts[i + 1].lowercase() in mailboxRoots) {
                if (i + 2 >= parts.size) return false
                if (parts[i + 2].lowercase() !in mailboxExcludedQueues) return false
                return parts.size >= i + 4
            }

            i++
        }
        return false
    }

    /**
     * True when [relativePath] is under the Agents tree, an excluded-queue path/ancestor,
     * or any [localRelativePaths] under it is (covers Protolink.ru wiping nested Agents).
     */
    fun isForcePruneProtected(
        relativePath: String,
        localRelativePaths: Collection<String>? = null
    ): Boolean {
        if (isUnderAgentsTree(relativePath)) return true
        if (matchesOpenQueueOrAgentsRolesAncestor(relativePath)) return true
        if (localRelativePaths == null) return false
        val norm = PathUtil.normalize(relativePath)
        val prefix = if (norm.isEmpty()) "" else "$norm/"
        return localRelativePaths.any { candidate ->
            val p = PathUtil.normalize(candidate)
            val under =
                norm.isEmpty() || p == norm || p.startsWith(prefix)
            under && (isUnderAgentsTree(p) || matchesOpenQueueOrAgentsRolesAncestor(p))
        }
    }
}
