package org.synapseworks.pageharbor

import org.synapseworks.pageharbor.privacy.R as PrivacyR
import android.content.Context
import androidx.core.content.edit
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import org.json.JSONObject
import java.security.MessageDigest

internal data class FilingOverview(val state: String = "unconfigured", val device: String? = null,
    val folder: String? = null, val pending: Int = 0, val confirmed: Int = 0, val documents: Map<String, String> = emptyMap())

internal object ScannerFiling {
    val endpoint: Uri = Uri.parse("content://org.synapseworks.rmesync.filing")
    fun prefs(c: Context) = c.getSharedPreferences("scanner-filing-receipts", Context.MODE_PRIVATE)

    private fun status(c: Context, tree: String, keys: List<String> = emptyList()): Bundle? = runCatching {
        if (tree != ScanSyncCopies.linkedFolder(c) || !SyncCompanion.trusted(c) || c.packageManager.resolveContentProvider(endpoint.authority!!, 0)?.packageName != SyncCompanion.PACKAGE) return null
        c.contentResolver.call(endpoint, "status", tree, Bundle().apply {
            putStringArrayList("keys", ArrayList(keys))
        })
    }.getOrNull()

    private fun lastScope(c: Context) = c.getSharedPreferences("scanner-filing-approval", Context.MODE_PRIVATE)

    private fun rememberScope(c: Context, tree: String, reply: Bundle?) {
        if (reply == null) return
        val prefs = lastScope(c)
        val approval = reply.getString("approval")
        if (approval == null) {
            if (prefs.getString("tree", null) == tree) prefs.edit().clear().apply()
        } else if (prefs.getString("tree", null) != tree || prefs.getString("approval", null) != approval) {
            prefs.edit().putString("tree", tree).putString("approval", approval).apply()
        }
    }

    fun approval(c: Context, tree: String): String? {
        if (tree != ScanSyncCopies.linkedFolder(c)) return null
        val reply = status(c, tree)
        rememberScope(c, tree, reply)
        return lastScope(c).takeIf { it.getString("tree", null) == tree }?.getString("approval", null)
    }

    fun canNotify(c: Context, tree: String, scope: String): Boolean {
        val live = status(c, tree) ?: return false
        return scope.isNotBlank() && live.getString("state") == "ready" && live.getString("approval") == scope
    }

    fun receiptUnavailable(c: Context, documentId: String, approval: String) {
        prefs(c).edit {
            putString(documentId, JSONObject().put("approval", approval).put("untracked", true).toString())
        }
    }

    fun prepare(c: Context, documentId: String, approval: String, uri: Uri) {
        val name = c.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            check(it.moveToFirst()); it.getString(0)
        } ?: error("Missing export")
        val digest = MessageDigest.getInstance("SHA-256")
        requireNotNull(c.contentResolver.openInputStream(uri)).use { input ->
            val buffer = ByteArray(65536)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }
        val contentHash = hex(digest.digest())
        val key = hex(digest.digest((name + "\u0000" + contentHash).toByteArray(Charsets.UTF_8)))
        val row = JSONObject().put("key", key).put("approval", approval)
        check(prefs(c).edit().putString(documentId, row.toString()).commit())
    }

    fun failed(c: Context, documentId: String, approval: String) {
        prefs(c).edit().putString(documentId, JSONObject().put("approval", approval).put("failed", true).toString()).apply()
    }

    fun overview(c: Context): FilingOverview {
        val tree = ScanSyncCopies.linkedFolder(c)
        val current = tree?.let { status(c, it) }
        if (tree != null) rememberScope(c, tree, current)
        val grant = current?.getString("approval")
        val state = current?.getString("state") ?: if (tree == null) "unconfigured" else "unavailable"
        val device = current?.getString("device")
        val folder = current?.getString("folder")
        val entries = prefs(c).all.mapNotNull { (id, value) ->
            (value as? String)?.let { runCatching { id to JSONObject(it) }.getOrNull() }
        }
        val candidates = entries.filter { (_, row) -> grant != null && row.optString("approval") == grant && row.has("key") && !row.has("delivered") }
        val verified = mutableMapOf<String, String>()
        candidates.chunked(100).forEach { group ->
            val reply = status(c, requireNotNull(tree), group.map { it.second.getString("key") })
            if (reply?.getString("approval") == grant) reply?.getBundle("receipts")?.let { receipts ->
                group.forEach { (_, row) ->
                    val key = row.getString("key")
                    receipts.getString(key)?.let { verified[key] = it }
                }
            }
        }
        var pending = 0
        var confirmed = 0
        val rows = entries.associate { (id, row) ->
            val same = grant != null && grant == row.optString("approval")
            if (same && !row.has("delivered") && row.optString("key") in verified) {
                row.put("delivered", verified.getValue(row.getString("key")))
                prefs(c).edit().putString(id, row.toString()).apply()
            }
            val label = when {
                row.has("delivered") -> {
                    if (same) confirmed++
                    c.getString(PrivacyR.string.filing_delivered, row.getString("delivered"))
                }
                row.optBoolean("failed") -> c.getString(PrivacyR.string.filing_failed)
                row.optBoolean("untracked") -> c.getString(PrivacyR.string.filing_untracked)
                !same && state == "unavailable" -> {
                    if (tree != null && lastScope(c).getString("tree", null) == tree &&
                        lastScope(c).getString("approval", null) == row.optString("approval")) pending++
                    c.getString(PrivacyR.string.filing_untracked)
                }
                !same -> c.getString(PrivacyR.string.filing_inactive)
                else -> {
                    pending++
                    if (state == "needs_folder") c.getString(PrivacyR.string.filing_needs_folder) else if (state == "paused") c.getString(PrivacyR.string.filing_queued) else c.getString(PrivacyR.string.filing_pending, device ?: c.getString(PrivacyR.string.filing_device))
                }
            }
            id to label
        }
        return FilingOverview(state, device, folder, pending, confirmed, rows)
    }
}
