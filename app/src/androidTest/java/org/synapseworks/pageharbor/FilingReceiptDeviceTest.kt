package org.synapseworks.pageharbor

import android.content.ContentUris
import android.provider.MediaStore
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.security.MessageDigest

@SdkSuppress(minSdkVersion = 29)
class FilingReceiptDeviceTest {
    @Test fun physicalScannerStatusMatchesExactExport() {
        val args = InstrumentationRegistry.getArguments()
        val token = args.getString("syntheticScanToken")
        val folder = args.getString("syntheticFolderToken")
        assumeTrue(token != null && folder != null)
        require(token!!.matches(Regex("[a-f0-9]{8}")) && folder!!.matches(Regex("[a-f0-9]{8}")))
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        check(context.packageName == "org.synapseworks.pageharbor.phase2test")
        val name = "ScanSyncQA$token.pdf"
        val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val id = context.contentResolver.query(collection, arrayOf("_id"), "_display_name = ? AND relative_path = ?",
            arrayOf(name, "Download/RME-Sync-QA-$folder/"), null)!!.use { c ->
            check(c.moveToFirst()); c.getLong(0).also { check(!c.moveToNext()) }
        }
        val digest = MessageDigest.getInstance("SHA-256")
        context.contentResolver.openInputStream(ContentUris.withAppendedId(collection, id))!!.use { input ->
            val buffer = ByteArray(65536)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }
        val key = hex(MessageDigest.getInstance("SHA-256").digest((name + "\u0000" + hex(digest.digest())).toByteArray()))
        val row = ScannerFiling.prefs(context).all.entries.singleOrNull { (_, value) ->
            value is String && JSONObject(value).optString("key") == key
        }
        val state = ScannerFiling.overview(context)
        when (args.getString("filingExpected")) {
            "pending" -> {
                assertTrue(state.pending >= 1)
                assertTrue(state.documents[row!!.key]?.startsWith("Pending delivery") == true)
            }
            "delivered" -> {
                assertTrue(state.confirmed >= 1)
                val labelDigest = args.getString("destinationLabelSha256")
                require(labelDigest?.matches(Regex("[a-f0-9]{64}")) == true)
                assertEquals(labelDigest, hex(MessageDigest.getInstance("SHA-256").digest(requireNotNull(state.folder).toByteArray())))
                assertTrue(state.documents[row!!.key]?.startsWith("Delivered") == true)
            }
            "paused" -> {
                assertTrue(state.pending >= 1)
                assertEquals("Queued · filing paused", state.documents[row!!.key])
            }
            "revoked" -> {
                assertNull(row)
                assertEquals("unconfigured", state.state)
            }
            else -> error("Expected receipt state is required")
        }
    }
}
