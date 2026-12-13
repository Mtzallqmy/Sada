package app.sada

import java.net.URI

data class Entry(val uri: String, val title: String)
data class Cursor(val uri: String, val position: Long)
data class Queue(val items: List<Entry>, val index: Int, val position: Long)

object QueuePolicy {
    const val LIMIT = 200

    fun allowed(value: String): Boolean {
        if (value.length !in 1..4096) return false
        val uri = runCatching { URI(value) }.getOrNull() ?: return false
        return uri.scheme == "content" && !uri.rawAuthority.isNullOrBlank() &&
            uri.rawAuthority.matches(Regex("[a-zA-Z0-9_.-]+")) && !uri.path.isNullOrBlank()
    }

    fun restore(entries: List<Entry>, cursor: Cursor?): Queue? {
        val items = entries.asSequence().filter { allowed(it.uri) }
            .distinctBy { it.uri }.take(LIMIT).toList()
        if (items.isEmpty()) return null
        val index = items.indexOfFirst { it.uri == cursor?.uri }
        val offset = if (index >= 0) cursor!!.position.coerceIn(0, Long.MAX_VALUE / 1000) else 0
        return Queue(items, index.coerceAtLeast(0), offset)
    }

    fun parameter(value: Float, pitch: Boolean = false): Float {
        require(value.isFinite())
        return if (pitch) value.coerceIn(.5f, 2f) else value.coerceIn(.25f, 4f)
    }
}
