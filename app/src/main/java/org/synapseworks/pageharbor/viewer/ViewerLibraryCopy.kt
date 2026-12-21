package org.synapseworks.pageharbor.viewer

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.system.Os
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.synapseworks.pageharbor.document.session.*
import org.synapseworks.pageharbor.library.LibraryRepository
import org.synapseworks.pageharbor.library.LibraryResult

internal const val EDIT_VIEWER_COPY = "org.synapseworks.pageharbor.EDIT_VIEWER_COPY"

internal object ViewerLibraryCopy {
    private val lock = Mutex()
    private var ticket: Pair<String, String>? = null
    @Synchronized fun offer(documentId: String): String {
        val token = UUID.randomUUID().toString()
        ticket = token to documentId
        return token
    }
    @Synchronized fun take(token: String?): String? =
        ticket?.takeIf { it.first == token }?.second?.also { ticket = null }

    suspend fun clean(context: Context) = lock.withLock {
        File(context.cacheDir, "viewer-copy").deleteRecursively()
    }

    suspend fun save(context: Context, client: PdfDisplayClient, title: String): String = lock.withLock {
        require(client.count <= DEFAULT_DOCUMENT_INPUT_LIMITS.maxPages)
        val root = File(context.cacheDir, "viewer-copy")
        root.deleteRecursively()
        if (!root.mkdirs()) throw IOException()
        try {
            fun resource(file: File) = DocumentResource(Uri.fromFile(file).toString(), DocumentResourceOwnership.USER_OR_EXTERNAL)
            val original = File(root, "original.pdf")
            client.copyOriginal(original)
            val pages = List(client.count) { i ->
                currentCoroutineContext().ensureActive()
                val bitmap = client.render(i)
                try {
                    val image = File(root, "$i.jpg")
                    image.outputStream().use { if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 96, it)) throw IOException() }
                    DocumentPage(DocumentPageId(i.toLong() + 1), resource(image), DocumentSourceCategory.RENDERED_PDF_PAGE,
                        imageMetadata = DocumentImageMetadata(image.length(), bitmap.width, bitmap.height))
                } finally { bitmap.recycle() }
            }
            currentCoroutineContext().ensureActive()
            val document = DocumentSession(pages = pages, directPdfSource = resource(original), directPdfPageIds = pages.map { it.id })
            val saved = LibraryRepository(context).saveSession(document, title, null, null, null)
            (saved as? LibraryResult.Success)?.value?.id ?: throw IOException()
        } finally { root.deleteRecursively() }
    }
}
