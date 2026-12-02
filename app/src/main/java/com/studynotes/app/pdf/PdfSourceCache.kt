package com.studynotes.app.pdf

import android.content.Context
import android.net.Uri

object PdfSourceCache {
    private const val MAX_OPEN = 7
    private val map = LinkedHashMap<Long, PdfPageSource>(16, 0.75f, true)

    fun get(id: Long): PdfPageSource? = synchronized(map) { map[id] }

    suspend fun openIfNeeded(context: Context, id: Long, uri: String): PdfPageSource? {
        synchronized(map) { map[id] }?.let { return it }
        val s = PdfPageSource(context.applicationContext, Uri.parse(uri))
        if (!s.open()) { s.close(); return null }
        val evicted = ArrayList<PdfPageSource>()
        var existing: PdfPageSource? = null
        synchronized(map) {
            existing = map[id]
            if (existing == null) {
                map[id] = s
                while (map.size > MAX_OPEN) {
                    val eldest = map.keys.first()
                    map.remove(eldest)?.let { evicted.add(it) }
                }
            }
        }
        evicted.forEach { it.close() }
        val ex = existing
        if (ex != null) { s.close(); return ex }
        return s
    }

    fun remove(id: Long) {
        val s = synchronized(map) { map.remove(id) }
        s?.close()
    }

    fun trim(keepId: Long?) {
        val toClose = ArrayList<PdfPageSource>()
        synchronized(map) {
            val iter = map.entries.iterator()
            while (iter.hasNext()) {
                val e = iter.next()
                if (e.key != keepId) { toClose.add(e.value); iter.remove() }
            }
        }
        toClose.forEach { it.close() }
    }
}
