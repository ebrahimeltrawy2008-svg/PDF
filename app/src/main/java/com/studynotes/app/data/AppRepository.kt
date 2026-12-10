package com.studynotes.app.data

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.room.withTransaction
import com.studynotes.app.data.local.AppDatabase
import com.studynotes.app.data.local.entity.DefaultFolderColor
import com.studynotes.app.data.local.entity.DocumentEntity
import com.studynotes.app.data.local.entity.FolderEntity
import com.studynotes.app.data.local.entity.BookmarkCategoryEntity
import com.studynotes.app.data.local.entity.PageAnnotationEntity
import com.studynotes.app.data.local.entity.PageBookmarkEntity
import com.studynotes.app.data.model.PageAnnotations
import com.studynotes.app.pdf.PageLayouts
import com.studynotes.app.pdf.PageRef
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.UUID

class AppRepository(context: Context, db: AppDatabase) {

    private val database: AppDatabase = db
    private val appContext: Context = context.applicationContext
    private val resolver: ContentResolver = appContext.contentResolver
    private val folderDao = db.folderDao()
    private val documentDao = db.documentDao()
    private val annotationDao = db.pageAnnotationDao()
    private val bookmarkDao = db.bookmarkDao()

    // ---------- Folders ----------

    fun observeFolders(parentId: Long?): Flow<List<FolderEntity>> = folderDao.observeChildren(parentId)

    fun observeAllFolders(): Flow<List<FolderEntity>> = folderDao.observeAll()

    fun searchFolders(query: String): Flow<List<FolderEntity>> = folderDao.search(escapeLike(query))

    suspend fun getFolder(id: Long): FolderEntity? = folderDao.getById(id)

    suspend fun createFolder(
        name: String,
        parentId: Long?,
        colorArgb: Int = DefaultFolderColor
    ): Long = folderDao.insert(
        FolderEntity(parentId = parentId, name = name.trim(), colorArgb = colorArgb)
    )

    suspend fun renameFolder(id: Long, name: String) {
        folderDao.rename(id, name.trim(), System.currentTimeMillis())
    }

    suspend fun setFolderColor(id: Long, colorArgb: Int) {
        folderDao.setColor(id, colorArgb, System.currentTimeMillis())
    }

    /** Returns false if the move would create a cycle or the target does not exist. */
    suspend fun moveFolder(id: Long, newParentId: Long?): Boolean = withContext(Dispatchers.IO) {
        val all = folderDao.getAll()
        if (all.none { it.id == id }) return@withContext false
        if (newParentId != null) {
            if (newParentId == id) return@withContext false
            if (all.none { it.id == newParentId }) return@withContext false
            if (newParentId in descendantIds(all, id)) return@withContext false
        }
        folderDao.move(id, newParentId, System.currentTimeMillis())
        true
    }

    /**
     * Deletes a folder. With [deleteContents] false, the folders and files directly inside it move up
     * into its parent folder (or the main screen) first, so only the folder itself goes.
     */
    suspend fun deleteFolder(id: Long, deleteContents: Boolean = true) = withContext(Dispatchers.IO) {
        val folders = folderDao.getAll()
        if (!deleteContents) {
            val parentId = folders.firstOrNull { it.id == id }?.parentId
            val now = System.currentTimeMillis()
            folders.filter { it.parentId == id }.forEach { folderDao.move(it.id, parentId, now) }
            documentDao.getAll().filter { it.folderId == id }.forEach { documentDao.move(it.id, parentId) }
            folderDao.delete(id)
            return@withContext
        }
        val doomedFolders = descendantIds(folders, id) + id
        val doomedDocs = documentDao.getAll()
            .filter { doc ->
                val fid = doc.folderId
                fid != null && fid in doomedFolders
            }
        val doomedUris = doomedDocs.map { it.uriString }
        folderDao.delete(id)
        doomedDocs.forEach { com.studynotes.app.pdf.PdfSourceCache.remove(it.id) }
        releaseUnusedPermissions(doomedUris)
        deleteLocalCopies(doomedUris)
    }

    // ---------- Documents ----------

    fun observeDocuments(folderId: Long?): Flow<List<DocumentEntity>> = documentDao.observeInFolder(folderId)

    fun searchDocuments(query: String): Flow<List<DocumentEntity>> = documentDao.search(escapeLike(query))

    fun observeRecentDocuments(limit: Int = 10): Flow<List<DocumentEntity>> = documentDao.observeRecent(limit)

    fun observeDocument(id: Long): Flow<DocumentEntity?> = documentDao.observeById(id)

    suspend fun getDocument(id: Long): DocumentEntity? = documentDao.getById(id)

    suspend fun importPdf(uri: Uri, folderId: Long?, copy: Boolean): Result<DocumentEntity> = withContext(Dispatchers.IO) {
        runCatching {
            if (copy) {
                importAsCopy(uri, folderId)
            } else {
                try {
                    resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                } catch (_: SecurityException) {
                    // Provider does not offer persistable permissions; continue with the transient grant.
                }
                val pageCount = resolver.openFileDescriptor(uri, "r")?.use { pfd ->
                    PdfRenderer(pfd).use { renderer -> renderer.pageCount }
                } ?: throw IllegalStateException("Unable to open PDF")
                if (pageCount <= 0) throw IllegalStateException("PDF has no pages")

                val rawName = queryDisplayName(uri) ?: uri.lastPathSegment ?: "Untitled"
                val title = rawName.removeSuffix(".pdf").removeSuffix(".PDF").ifBlank { "Untitled" }
                val document = DocumentEntity(
                    folderId = folderId,
                    title = title,
                    uriString = uri.toString(),
                    fileSizeBytes = querySize(uri),
                    pageCount = pageCount
                )
                val id = documentDao.insert(document)
                document.copy(id = id)
            }
        }
    }

    /** Creates a note with a study page and, when chosen, a separate cover in front of it. */
    suspend fun createNote(
        title: String,
        folderId: Long?,
        pages: List<PageRef>
    ): Result<DocumentEntity> = withContext(Dispatchers.IO) {
        runCatching {
            require(pages.isNotEmpty() && pages.all { it.isTemplate })
            val file = writeNoteFile(pages)
            val document = DocumentEntity(
                folderId = folderId,
                title = title.ifBlank { "Untitled" },
                uriString = Uri.fromFile(file).toString(),
                fileSizeBytes = file.length(),
                pageCount = pages.size,
                pageLayout = PageLayouts.toStored(pages)
            )
            try {
                val id = documentDao.insert(document)
                document.copy(id = id)
            } catch (e: Exception) {
                file.delete()
                throw e
            }
        }
    }

    /** Placeholder PDF: the stored page layout supplies the actual paper and artwork. */
    private fun writeNoteFile(pages: List<PageRef>): File {
        val dir = File(appContext.filesDir, "notes").apply { mkdirs() }
        val file = File(dir, UUID.randomUUID().toString() + ".pdf")
        val pdf = android.graphics.pdf.PdfDocument()
        try {
            pages.forEachIndexed { index, ref ->
                val info = android.graphics.pdf.PdfDocument.PageInfo.Builder(
                    kotlin.math.ceil(ref.widthPt).toInt(), kotlin.math.ceil(ref.heightPt).toInt(), index + 1
                ).create()
                val page = pdf.startPage(info)
                page.canvas.drawColor(android.graphics.Color.WHITE)
                pdf.finishPage(page)
            }
            file.outputStream().use { out -> pdf.writeTo(out) }
        } catch (e: Exception) {
            file.delete()
            throw e
        } finally {
            pdf.close()
        }
        return file
    }

    /** Copies the PDF into the app's own storage and registers the copy, so the entry keeps
     * working when the original file is moved or deleted. */
    private suspend fun importAsCopy(uri: Uri, folderId: Long?): DocumentEntity {
        val rawName = queryDisplayName(uri) ?: uri.lastPathSegment ?: "Untitled"
        val title = rawName.removeSuffix(".pdf").removeSuffix(".PDF").ifBlank { "Untitled" }
        val target = copyInto(importedDir(), uri)
        try {
            val pageCount = ParcelFileDescriptor.open(target, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer -> renderer.pageCount }
            }
            if (pageCount <= 0) throw IllegalStateException("PDF has no pages")
            val document = DocumentEntity(
                folderId = folderId,
                title = title,
                uriString = Uri.fromFile(target).toString(),
                fileSizeBytes = target.length(),
                pageCount = pageCount
            )
            val id = documentDao.insert(document)
            return document.copy(id = id)
        } catch (e: Exception) {
            target.delete()
            throw e
        }
    }

    /** Copies the content behind [uri] into [dir] under a fresh unique name. */
    private fun copyInto(dir: File, uri: Uri): File {
        dir.mkdirs()
        val target = File(dir, UUID.randomUUID().toString() + ".pdf")
        try {
            val input = resolver.openInputStream(uri) ?: throw IllegalStateException("Unable to open PDF")
            input.use { src -> target.outputStream().use { out -> src.copyTo(out) } }
        } catch (e: Exception) {
            target.delete()
            throw e
        }
        return target
    }

    /**
     * Copies documents that still point at an outside uri (imported by reference in older versions)
     * into the app's own storage and re-points their entries at the copies. A document whose
     * original can no longer be opened keeps its old entry untouched, so nothing in the library
     * is lost; it is retried on the next app start. Returns how many documents were migrated.
     */
    suspend fun migrateReferencedDocuments(): Int = withContext(Dispatchers.IO) {
        val migratedUris = mutableListOf<String>()
        documentDao.getAll().forEach { doc ->
            val uri = Uri.parse(doc.uriString)
            if (uri.scheme != "content") return@forEach
            runCatching {
                val target = copyInto(importedDir(), uri)
                try {
                    ParcelFileDescriptor.open(target, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                        PdfRenderer(pfd).use { renderer -> renderer.pageCount }
                    }
                } catch (e: Exception) {
                    target.delete()
                    throw e
                }
                documentDao.updateSource(doc.id, Uri.fromFile(target).toString(), target.length())
                com.studynotes.app.pdf.PdfSourceCache.remove(doc.id)
                migratedUris.add(doc.uriString)
            }
        }
        releaseUnusedPermissions(migratedUris)
        migratedUris.size
    }

    /**
     * Opens a PDF handed over by another app ("Open with"). That grant is temporary, so the file is
     * copied into the app's own storage first; the library entry then keeps working after a restart.
     * Opening the same file again reuses the existing entry.
     */
    suspend fun importExternalPdf(
        uri: Uri,
        targetFolder: Long?,
        hints: DocumentNaming.Hints? = null
    ): Result<DocumentEntity> = withContext(Dispatchers.IO) {
        runCatching {
            val dir = openedDir().apply { mkdirs() }
            // The copy is named after the uri it came in on, so opening the same file a second time
            // finds the entry we already made instead of copying the whole PDF again.
            val target = File(dir, sourceKey(uri) + ".pdf")
            val targetUri = Uri.fromFile(target).toString()
            val existing = documentDao.getAll().firstOrNull { it.uriString == targetUri }
            if (existing != null) {
                // A file imported before its name could be read keeps the number until it is shared
                // again. A name that already reads like a real one is left exactly as the user saw it.
                if (!DocumentNaming.isRealName(existing.title)) {
                    val name = DocumentNaming.resolve(resolver, uri, queryDisplayName(uri), hints, target)
                    if (DocumentNaming.isRealName(name) && name != existing.title) {
                        documentDao.rename(existing.id, name)
                        return@runCatching existing.copy(title = name)
                    }
                }
                return@runCatching existing
            }

            try {
                val input = resolver.openInputStream(uri) ?: throw IllegalStateException("Unable to open PDF")
                input.use { src -> target.outputStream().use { out -> src.copyTo(out) } }
                val pageCount = ParcelFileDescriptor.open(target, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer -> renderer.pageCount }
                }
                if (pageCount <= 0) throw IllegalStateException("PDF has no pages")

                // The provider often answers with a number. The sending app's own hints and the
                // PDF's Title are tried before that number is accepted as the name.
                val title = DocumentNaming.resolve(resolver, uri, queryDisplayName(uri), hints, target)
                database.withTransaction {
                    // A deleted folder is no longer a valid destination. Check it together with insert.
                    val folderId = targetFolder?.takeIf { folderDao.getById(it) != null }
                    val document = DocumentEntity(
                        folderId = folderId,
                        title = title,
                        uriString = targetUri,
                        fileSizeBytes = target.length(),
                        pageCount = pageCount
                    )
                    document.copy(id = documentDao.insert(document))
                }
            } catch (e: Exception) {
                target.delete()
                throw e
            }
        }
    }

    /** Stable, filesystem-safe name for a PDF handed over by another app, derived from its uri. */
    private fun sourceKey(uri: Uri): String =
        MessageDigest.getInstance("SHA-256")
            .digest(uri.toString().toByteArray(Charsets.UTF_8))
            .take(16)
            .joinToString("") { "%02x".format(it) }

    private fun openedDir() = File(appContext.filesDir, "opened")

    private fun importedDir() = File(appContext.filesDir, "imported")

    private fun notesDir() = File(appContext.filesDir, "notes")

    private fun deleteLocalCopies(uris: List<String>) {
        val copyDirs = listOf(openedDir(), importedDir(), notesDir())
        uris.forEach { s ->
            val uri = Uri.parse(s)
            if (uri.scheme == "file") {
                val f = File(uri.path ?: return@forEach)
                if (f.parentFile in copyDirs) f.delete()
            }
        }
    }

    suspend fun renameDocument(id: Long, title: String) {
        documentDao.rename(id, title.trim())
    }

    suspend fun moveDocument(id: Long, folderId: Long?): Boolean {
        if (folderId != null && folderDao.getById(folderId) == null) return false
        documentDao.move(id, folderId)
        return true
    }

    suspend fun updateLastOpened(id: Long, page: Int) {
        documentDao.updateLastOpened(id, page, System.currentTimeMillis())
    }

    /**
     * Writes a whole page arrangement in one transaction: the annotations of every page at its new
     * position, the arrangement itself, and the page to reopen on. Doing it in one go means a page's
     * ink can never end up on another page, even if the app is closed halfway through.
     */
    suspend fun applyPageStructure(
        documentId: Long,
        layout: String?,
        pageCount: Int,
        annotations: Map<Int, PageAnnotations>,
        lastPage: Int,
        bookmarks: Map<Int, List<Long>>? = null
    ) {
        database.withTransaction {
            annotationDao.deleteForDocument(documentId)
            annotations.forEach { (index, page) ->
                if (!page.isEmpty) {
                    annotationDao.upsert(
                        PageAnnotationEntity(
                            documentId = documentId,
                            pageIndex = index,
                            strokes = page.strokes,
                            tapes = page.tapes,
                            texts = page.texts,
                            images = page.images
                        )
                    )
                }
            }
            documentDao.updateLayout(documentId, layout, pageCount)
            documentDao.updateLastOpened(documentId, lastPage, System.currentTimeMillis())
            // Bookmarks belong to the page they mark, so they move with it when pages are rearranged.
            if (bookmarks != null) {
                bookmarkDao.deleteForDocument(documentId)
                bookmarks.forEach { (page, categories) ->
                    categories.forEach { categoryId ->
                        bookmarkDao.add(
                            PageBookmarkEntity(
                                documentId = documentId,
                                pageIndex = page,
                                categoryId = categoryId
                            )
                        )
                    }
                }
            }
        }
    }

    /** Insert exactly one page, without decoding and rewriting the drawing on every other page. */
    suspend fun insertStudyPageStructure(
        documentId: Long, layout: String?, pageCount: Int, at: Int, pendingEdits: Map<Int, PageAnnotations>
    ) = database.withTransaction {
        pendingEdits.forEach { (index, ink) -> savePageAnnotations(documentId, index, ink) }
        annotationDao.stagePageInsertion(documentId, at)
        annotationDao.finishPageInsertion(documentId, at)
        bookmarkDao.stagePageInsertion(documentId, at)
        bookmarkDao.finishPageInsertion(documentId, at)
        documentDao.updateLayout(documentId, layout, pageCount)
        documentDao.updateLastOpened(documentId, at, System.currentTimeMillis())
    }

    // ---------- Bookmarks ----------

    fun observeBookmarkCategories(): Flow<List<BookmarkCategoryEntity>> = bookmarkDao.observeCategories()

    fun observePageBookmarks(documentId: Long): Flow<List<PageBookmarkEntity>> =
        bookmarkDao.observeForDocument(documentId)

    suspend fun addBookmarkCategory(name: String, color: Int): Long {
        val position = bookmarkDao.lastPosition() + 1
        return bookmarkDao.insertCategory(
            BookmarkCategoryEntity(name = name.trim(), color = color, position = position)
        )
    }

    suspend fun updateBookmarkCategory(id: Long, name: String, color: Int) =
        bookmarkDao.updateCategory(id, name.trim(), color)

    suspend fun deleteBookmarkCategory(id: Long) = bookmarkDao.deleteCategory(id)

    suspend fun addPageBookmark(documentId: Long, pageIndex: Int, categoryId: Long) =
        bookmarkDao.add(
            PageBookmarkEntity(documentId = documentId, pageIndex = pageIndex, categoryId = categoryId)
        )

    suspend fun removePageBookmark(documentId: Long, pageIndex: Int, categoryId: Long) =
        bookmarkDao.remove(documentId, pageIndex, categoryId)

    /**
     * Copies a PDF the reader picked into the app's own storage, so its pages can be inserted into a
     * document and still open after the original file moves. Returns the copy and its page count.
     */
    suspend fun importPagePdf(uri: Uri): Result<InsertedPdf> = withContext(Dispatchers.IO) {
        runCatching {
            val target = copyInto(insertedDir(), uri)
            try {
                val pageCount = ParcelFileDescriptor.open(target, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer -> renderer.pageCount }
                }
                if (pageCount <= 0) throw IllegalStateException("PDF has no pages")
                InsertedPdf(Uri.fromFile(target).toString(), pageCount)
            } catch (e: Exception) {
                target.delete()
                throw e
            }
        }
    }

    private fun insertedDir() = File(appContext.filesDir, "inserted")

    /** Removes the PDF copies that only existed to supply inserted pages. */
    private fun deleteInsertedCopies(uris: List<String>) {
        val dir = insertedDir()
        uris.forEach { source ->
            val parsed = Uri.parse(source)
            if (parsed.scheme != "file") return@forEach
            val file = File(parsed.path ?: return@forEach)
            if (file.parentFile?.absolutePath == dir.absolutePath) file.delete()
        }
    }

    suspend fun deleteDocument(id: Long) = withContext(Dispatchers.IO) {
        val doc = documentDao.getById(id) ?: return@withContext
        documentDao.delete(id)
        com.studynotes.app.pdf.PdfSourceCache.remove(id)
        releaseUnusedPermissions(listOf(doc.uriString))
        deleteLocalCopies(listOf(doc.uriString))
        deleteInsertedCopies(com.studynotes.app.pdf.PageLayouts.sources(doc.pageLayout))
    }

    // ---------- Annotations ----------

    fun observeFirstPagePreview(documentId: Long) = annotationDao.observeFirstPage(documentId)

    suspend fun getPageAnnotations(documentId: Long, pageIndex: Int): PageAnnotations {
        val entity = annotationDao.getForPage(documentId, pageIndex) ?: return PageAnnotations()
        return PageAnnotations(entity.strokes, entity.tapes, entity.texts, entity.images)
    }

    suspend fun getAllPageAnnotations(documentId: Long): Map<Int, PageAnnotations> =
        annotationDao.getForDocument(documentId).associate { it.pageIndex to PageAnnotations(it.strokes, it.tapes, it.texts, it.images) }

    suspend fun savePageAnnotations(documentId: Long, pageIndex: Int, annotations: PageAnnotations) {
        if (annotations.isEmpty) {
            annotationDao.deleteForPage(documentId, pageIndex)
        } else {
            annotationDao.upsert(
                PageAnnotationEntity(
                    documentId = documentId,
                    pageIndex = pageIndex,
                    strokes = annotations.strokes,
                    tapes = annotations.tapes,
                    texts = annotations.texts,
                    images = annotations.images
                )
            )
        }
    }

    // ---------- Helpers ----------

    private fun queryDisplayName(uri: Uri): String? = try {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) cursor.getString(index) else null
            } else null
        }
    } catch (_: Exception) {
        null
    }

    private fun querySize(uri: Uri): Long = try {
        resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (index >= 0 && !cursor.isNull(index)) cursor.getLong(index) else 0L
            } else 0L
        } ?: 0L
    } catch (_: Exception) {
        0L
    }

    private suspend fun releaseUnusedPermissions(uris: List<String>) {
        if (uris.isEmpty()) return
        val stillUsed = documentDao.getAll().map { it.uriString }.toSet()
        uris.distinct().filter { it !in stillUsed }.forEach { uriString ->
            try {
                resolver.releasePersistableUriPermission(
                    Uri.parse(uriString),
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {
                // Permission was not persisted or already released.
            }
        }
    }

    private fun descendantIds(all: List<FolderEntity>, rootId: Long): Set<Long> {
        val childrenByParent = all.groupBy { it.parentId }
        val result = mutableSetOf<Long>()
        val queue = ArrayDeque<Long>()
        queue.add(rootId)
        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            childrenByParent[current]?.forEach { child ->
                if (result.add(child.id)) queue.add(child.id)
            }
        }
        return result
    }

    private fun escapeLike(query: String): String =
        query.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
}

/** A PDF copied into the app so its pages can be inserted into a document. */
data class InsertedPdf(val uriString: String, val pageCount: Int)
