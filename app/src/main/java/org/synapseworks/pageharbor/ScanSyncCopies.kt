package org.synapseworks.pageharbor

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import androidx.core.content.edit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Saved Library originals always remain private. Only new saves after opt-in produce a copy. */
internal object ScanSyncCopies {
    private fun preferences(context: Context) = context.getSharedPreferences("scan-sync-copies", Context.MODE_PRIVATE)

    // A folder saved by a pre-consent build is not permission. Re-enabling even
    // the same path creates a new activation, invalidating outstanding writes.
    private const val CONSENT = "phoneCopiesConsentV1"
    private const val FOLDER = "downloadsFolder"
    private const val LINK = "syncStatusConsentV1"
    private data class Activation(val folder: String, val id: String)

    private fun activation(context: Context): Activation? {
        val values = preferences(context).all
        val id = values[CONSENT] as? String ?: return null
        return Activation(values[FOLDER] as? String ?: return null, id)
    }

    fun folder(context: Context): String? = activation(context)?.folder

    fun candidateFolder(tree: Uri): String? {
        if (tree.scheme != "content" || tree.authority != "com.android.externalstorage.documents" ||
            tree.pathSegments.size != 2 || tree.pathSegments.first() != "tree") return null
        val id = runCatching { android.provider.DocumentsContract.getTreeDocumentId(tree) }.getOrNull() ?: return null
        val path = id.removePrefix("primary:")
        val segments = path.split('/')
        if (id == path || segments.size < 2 || segments.first() != Environment.DIRECTORY_DOWNLOADS ||
            segments.any { it.isBlank() || it.startsWith('.') || it.contains('\\') || it.any(Char::isISOControl) }) return null
        return "$path/"
    }

    @Synchronized
    fun enableAfterConsent(context: Context, tree: Uri): Boolean {
        if (Build.VERSION.SDK_INT < 29) return false
        val path = candidateFolder(tree) ?: return false
        // Only retain the relative path. MediaStore owns the rows we insert.
        preferences(context).edit {
            putString(FOLDER, path)
            remove(LINK)
            putString(CONSENT, java.util.UUID.randomUUID().toString())
        }
        return true
    }

    @Synchronized
    fun disable(context: Context) {
        preferences(context).edit {
            remove(FOLDER)
            remove(CONSENT)
            remove(LINK)
        }
    }

    @Synchronized
    fun linkAfterConsent(context: Context, folder: String): Boolean {
        val active = activation(context) ?: return false
        if (folder != active.folder || !SyncCompanion.trusted(context)) return false
        preferences(context).edit { putString(LINK, active.id) }
        return true
    }

    fun unlink(context: Context) = preferences(context).edit { remove(LINK) }

    fun linkedFolder(context: Context): String? = activation(context)?.takeIf {
        preferences(context).getString(LINK, null) == it.id
    }?.folder

    fun eligible(session: org.synapseworks.pageharbor.document.session.DocumentSession) =
        session.libraryDocument == null && session.pages.isNotEmpty() &&
            session.pages.all { it.sourceCategory == org.synapseworks.pageharbor.document.session.DocumentSourceCategory.SCAN }

    @RequiresApi(29)
    suspend fun publish(context: Context, title: String, allowed: () -> Boolean, documentId: String? = null, write: suspend (Uri) -> Boolean): Boolean {
        val active = activation(context) ?: return false
        val target = active.folder
        if (!allowed()) return false
        var approval: String? = null
        val resolver = context.contentResolver
        var pending: Uri? = null
        try {
            val name = title.filter { it.isLetterOrDigit() || it in " -_" }.trim().take(80).ifBlank { "Scan" }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "$name.pdf")
                put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf")
                put(MediaStore.MediaColumns.RELATIVE_PATH, target)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return false
            pending = uri
            if (!write(uri)) return false
            currentCoroutineContext().ensureActive()
            if (activation(context) != active || !allowed()) return false
            // Receipts are optional. A companion outage or revoked delivery must
            // never suppress the independently approved local PDF.
            val scope = documentId?.let { ScannerFiling.approval(context, target) }
            if (documentId != null && scope != null) {
                approval = scope
                try {
                    ScannerFiling.prepare(context, documentId, scope, uri)
                } catch (_: Exception) {
                    ScannerFiling.receiptUnavailable(context, documentId, scope)
                }
            }
            currentCoroutineContext().ensureActive()
            synchronized(this) {
                if (activation(context) != active || !allowed()) return false
                if (resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null) != 1) return false
                pending = null
            }
            // Only a live, matching background approval permits this data-free
            // Android 14+ hint. Cached scopes can only track private receipts.
            if (Build.VERSION.SDK_INT >= 34 && scope != null && activation(context) == active &&
                ScannerFiling.canNotify(context, target, scope)) {
                val signal = android.content.Intent("org.synapseworks.rmesync.NEW_SCAN")
                    .setClassName(SyncCompanion.PACKAGE, "org.synapseworks.rmesync.NewScanHint")
                val options = android.app.BroadcastOptions.makeBasic().setShareIdentityEnabled(true)
                runCatching { context.sendBroadcast(signal, null, options.toBundle()) }
            }
            return true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return false
        } finally {
            pending?.let {
                runCatching { resolver.delete(it, null, null) }
                if (documentId != null) approval?.let { scope -> ScannerFiling.failed(context, documentId, scope) }
            }
        }
    }
}
