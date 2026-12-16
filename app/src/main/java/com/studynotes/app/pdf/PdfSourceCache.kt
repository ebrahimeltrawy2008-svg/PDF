package com.studynotes.app.pdf

import android.content.Context
import android.net.Uri

object PdfSourceCache {
    private const val MAX_OPEN = 7

    private val map = LinkedHashMap<Long, PdfPageSource>(16, 0.75f, true)

    /** The document on screen. Its source is never evicted or closed while the reader is on it. */
    private var inUse: Long? = null

    /** Sources removed while their document was on screen, closed once the reader moves away. */
    private val retired = ArrayList<PdfPageSource>()

    fun get(id: Long): PdfPageSource? = synchronized(map) { map[id] }

    /**
     * Marks the document the reader is looking at. Nothing that happens to the cache may close that
     * document's source: closing it under the reader turns every page of an open file blank.
     */
    fun setInUse(id: Long?) {
        val toClose: List<PdfPageSource>
        synchronized(map) {
            if (inUse == id) return
            inUse = id
            toClose = retired.toList()
            retired.clear()
        }
        toClose.forEach { it.close() }
    }

    /**
     * Closes every open source except [keep]. Used when the tabs are switched off: without tabs
     * nothing but the document on screen is being held, so nothing else should stay in memory.
     */
    fun keepOnly(keep: Long?) {
        val toClose: List<PdfPageSource>
        synchronized(map) {
            val drop = map.keys.filter { it != keep }
            toClose = drop.mapNotNull { map.remove(it) }
        }
        toClose.forEach { it.close() }
    }

    /**
     * Returns the open source for [id], opening it if needed. [layoutJson] is the document's stored page
     * layout; a source opened with an older layout is replaced, so a page that was deleted, moved or
     * inserted never shows the previous arrangement.
     */
    suspend fun openIfNeeded(
        context: Context,
        id: Long,
        uri: String,
        layoutJson: String? = null
    ): PdfPageSource? {
        val version = (layoutJson ?: "").hashCode()
        synchronized(map) { map[id] }?.let { existing ->
            if (existing.layoutVersion == version && !existing.isClosed) return existing
            // Same file with a new page order: the pages are re-read in place, nothing is reopened.
            if (!existing.isClosed && existing.uriString == uri && existing.applyLayout(layoutJson)) {
                return existing
            }
            remove(id)
        }
        val s = PdfPageSource(context.applicationContext, Uri.parse(uri), layoutJson)
        if (!s.open()) {
            s.close()
            return null
        }
        val evicted = ArrayList<PdfPageSource>()
        var existing: PdfPageSource? = null
        synchronized(map) {
            existing = map[id]
            if (existing == null) {
                map[id] = s
                while (map.size > MAX_OPEN) {
                    // Never take away the source of the document being read.
                    val victim = map.keys.firstOrNull { it != inUse } ?: break
                    map.remove(victim)?.let { evicted.add(it) }
                }
            }
        }
        evicted.forEach { it.close() }
        val ex = existing
        if (ex != null) {
            s.close()
            return ex
        }
        return s
    }

    fun remove(id: Long) {
        val s = synchronized(map) { map.remove(id) }
        if (s != null) dismiss(id, s)
    }

    /** Keeps every open source except [keepId]. Sources of the document on screen are always kept. */
    fun trim(keepId: Long?) {
        val toClose = ArrayList<PdfPageSource>()
        val keep = ArrayList<Pair<Long, PdfPageSource>>()
        synchronized(map) {
            val iter = map.entries.iterator()
            while (iter.hasNext()) {
                val e = iter.next()
                if (e.key == keepId || e.key == inUse) {
                    keep.add(e.key to e.value)
                } else {
                    toClose.add(e.value)
                }
            }
            map.clear()
            keep.forEach { map[it.first] = it.second }
        }
        toClose.forEach { it.close() }
    }

    /** Closes now, or once the reader leaves the document that is using it. */
    private fun dismiss(id: Long, source: PdfPageSource) {
        val closeNow = synchronized(map) {
            if (inUse == id) {
                retired.add(source)
                false
            } else {
                true
            }
        }
        if (closeNow) source.close()
    }
}
