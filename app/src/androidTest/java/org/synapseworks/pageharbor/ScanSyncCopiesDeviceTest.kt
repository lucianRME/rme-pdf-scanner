package org.synapseworks.pageharbor

import android.net.Uri
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 29)
class ScanSyncCopiesDeviceTest {
    @Test
    fun onlyApprovedCompletedCopiesBecomeVisible() = runBlocking {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        check(ctx.packageName.endsWith(".phase2test"))
        val previous = ScanSyncCopies.folder(ctx)
        fun tree(path: String) = android.provider.DocumentsContract.buildTreeDocumentUri("com.android.externalstorage.documents", "primary:" + path.trimEnd('/'))
        val saved = mutableListOf<Uri>()
        val bytes = "%PDF-1.4\n% synthetic scanner handoff\n%%EOF".toByteArray()
        val resolver = ctx.contentResolver
        try {
            ScanSyncCopies.disable(ctx)
            ctx.getSharedPreferences("scan-sync-copies", 0).edit()
                .putString("downloadsFolder", "Download/Legacy/").apply()
            assertNull(ScanSyncCopies.folder(ctx))
            assertNull(ScanSyncCopies.linkedFolder(ctx))
            assertFalse(ScanSyncCopies.publish(ctx,"Synthetic", { true }) { error("Disabled") })
            assertFalse(ScanSyncCopies.enableAfterConsent(ctx, tree("Download/../Documents")))
            assertTrue(ScanSyncCopies.enableAfterConsent(ctx, tree("Download/RME Sync")))
            assertNull(ScanSyncCopies.linkedFolder(ctx))
            assertNull(ScannerFiling.approval(ctx, "Download/RME Sync/"))
            assertFalse(ScannerFiling.canNotify(ctx, "Download/RME Sync/", "fake"))
            assertFalse(ScanSyncCopies.linkAfterConsent(ctx, "Download/Other/"))
            assertFalse(ScanSyncCopies.publish(ctx,"Synthetic", { false }) { error("Locked") })
            assertTrue(ScanSyncCopies.publish(ctx,"RME test scan", { true }) { uri ->
                saved += uri
                resolver.openOutputStream(uri)!!.use { it.write(bytes) }
                true
            })
            assertArrayEquals(bytes, resolver.openInputStream(saved.single())!!.use { it.readBytes() })
            resolver.query(saved.single(), arrayOf(MediaStore.MediaColumns.RELATIVE_PATH, MediaStore.MediaColumns.IS_PENDING), null, null, null)!!.use {
                assertTrue(it.moveToFirst())
                assertEquals("Download/RME Sync/", it.getString(0))
                assertEquals(0, it.getInt(1))
            }
            assertFalse(ScanSyncCopies.publish(ctx,"RME cancelled", { true }) { uri ->
                saved += uri
                ScanSyncCopies.disable(ctx)
                true
            })
            resolver.query(saved.last(), arrayOf(MediaStore.MediaColumns._ID), null, null, null)!!.use {
                assertFalse(it.moveToFirst())
            }
            assertNull(ScanSyncCopies.folder(ctx))
            assertArrayEquals(bytes, resolver.openInputStream(saved.first())!!.use { it.readBytes() })
            assertTrue(ScanSyncCopies.enableAfterConsent(ctx, tree("Download/RME Sync")))
            assertFalse(ScanSyncCopies.publish(ctx,"RME replaced", { true }) { uri ->
                saved += uri
                resolver.openOutputStream(uri)!!.use { it.write(bytes) }
                ScanSyncCopies.disable(ctx)
                assertTrue(ScanSyncCopies.enableAfterConsent(ctx, tree("Download/RME Sync")))
                true
            })
            resolver.query(saved.last(), arrayOf(MediaStore.MediaColumns._ID), null, null, null)!!.use {
                assertFalse(it.moveToFirst())
            }
            assertArrayEquals(bytes, resolver.openInputStream(saved.first())!!.use { it.readBytes() })
        } finally {
            saved.forEach { resolver.delete(it,null,null) }
            if (previous != null) ScanSyncCopies.enableAfterConsent(ctx, tree(previous)) else ScanSyncCopies.disable(ctx)
        }
    }
}
