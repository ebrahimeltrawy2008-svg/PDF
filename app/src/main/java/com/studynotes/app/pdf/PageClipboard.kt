package com.studynotes.app.pdf

import com.studynotes.app.data.model.PageAnnotations
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The pages copied or cut anywhere in the app, ready to be pasted into any document.
 *
 * Each page remembers the file it comes from, so a page taken from one document still shows the right
 * page in another, and it keeps the ink, tape, text and pictures drawn on it. The clipboard lives as
 * long as the app does: switching documents, tabs or screens does not empty it, and every viewer sees
 * the same count so paste is offered wherever there is something to paste.
 */
object PageClipboard {

    private val _count = MutableStateFlow(0)

    /** How many pages are waiting to be pasted. */
    val count: StateFlow<Int> = _count.asStateFlow()

    private var pages: List<PageRef> = emptyList()
    private var annotations: Map<Int, PageAnnotations> = emptyMap()

    @Synchronized
    fun put(newPages: List<PageRef>, newAnnotations: Map<Int, PageAnnotations>) {
        pages = newPages.toList()
        annotations = newAnnotations.toMap()
        _count.value = pages.size
    }

    /** The copied pages, and the drawing on each of them by its position in the copy. */
    @Synchronized
    fun snapshot(): Pair<List<PageRef>, Map<Int, PageAnnotations>> = pages to annotations

    @Synchronized
    fun clear() {
        pages = emptyList()
        annotations = emptyMap()
        _count.value = 0
    }
}
