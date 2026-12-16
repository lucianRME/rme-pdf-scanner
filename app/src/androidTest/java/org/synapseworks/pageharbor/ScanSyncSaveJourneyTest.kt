package org.synapseworks.pageharbor

import android.graphics.Bitmap
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.filters.SdkSuppress
import org.junit.Assert.*
import org.junit.Test
import org.synapseworks.pageharbor.scanner.ScannerSpikeState
import java.io.File
import java.util.UUID

@SdkSuppress(minSdkVersion = 29)
class ScanSyncSaveJourneyTest {
    private fun node(predicate:(AccessibilityNodeInfo)->Boolean):AccessibilityNodeInfo {
        val automation=InstrumentationRegistry.getInstrumentation().uiAutomation
        repeat(70) {
            val queue=ArrayDeque<AccessibilityNodeInfo>()
            automation.rootInActiveWindow?.let(queue::add)
            while(queue.isNotEmpty()){
                val n=queue.removeFirst()
                if(n.packageName=="org.synapseworks.pageharbor.phase2test" && predicate(n)) return n
                for(i in 0 until n.childCount)n.getChild(i)?.let(queue::add)
            }
            Thread.sleep(150)
        }
        error("Expected Scanner control was unavailable")
    }
    private fun clickSave(){
        var n:AccessibilityNodeInfo?=node { it.text?.toString()=="Save to RME" }
        while(n!=null){if(n.isClickable && n.performAction(AccessibilityNodeInfo.ACTION_CLICK))return;n=n.parent}
        error("Save control unavailable")
    }

    @Test fun newlySavedCameraPageCreatesReadableCopy() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val activity = ActivityScenario.launch(MainActivity::class.java)
        check(ctx.packageName.endsWith(".phase2test"))
        val previous = ScanSyncCopies.folder(ctx)
        fun tree(path:String) = DocumentsContract.buildTreeDocumentUri("com.android.externalstorage.documents","primary:"+path.trimEnd('/'))
        val probe = androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("syntheticFolderToken")
        require(probe == null || probe.matches(Regex("[a-f0-9]{8}")))
        val scanToken = InstrumentationRegistry.getArguments().getString("syntheticScanToken")
        require(scanToken == null || scanToken.matches(Regex("[a-f0-9]{8}")))
        val name = "ScanSyncQA"+(scanToken ?: probe ?: UUID.randomUUID().toString().take(8))
        val folder = "Download/RME-Sync-QA-" + (probe ?: "local")
        val file = File.createTempFile("scan-sync-fixture",".jpg",ctx.cacheDir)
        val image = Bitmap.createBitmap(100,140,Bitmap.Config.ARGB_8888)
        try {
            image.eraseColor(android.graphics.Color.WHITE)
            file.outputStream().use { assertTrue(image.compress(Bitmap.CompressFormat.JPEG,90,it)) }
            assertTrue(ScanSyncCopies.enableAfterConsent(ctx,tree(folder)))
            if (probe != null && !ScanSyncCopies.linkAfterConsent(ctx, "$folder/")) {
                error("Companion fixture requires an approved test identity")
            }
            activity.onActivity { it.restoreCompletedSessionForTest(ScannerSpikeState.ResultSummary(1,false,null),pageUris=listOf(Uri.fromFile(file))) }
            clickSave()
            val field = node { it.isEditable }
            val args = android.os.Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,name) }
            assertTrue(field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,args))
            clickSave()
            val collection=MediaStore.Downloads.EXTERNAL_CONTENT_URI
            var id:Long?=null
            val deadline = android.os.SystemClock.elapsedRealtime() + 20000
            while (id == null && android.os.SystemClock.elapsedRealtime() < deadline) {
                ctx.contentResolver.query(collection,arrayOf("_id"),"_display_name = ? AND is_pending = 0",arrayOf(name+".pdf"),null)?.use {
                    if(it.moveToFirst()) id=it.getLong(0)
                }
                if(id==null) Thread.sleep(150)
            }
            val uri=android.content.ContentUris.withAppendedId(collection,requireNotNull(id))
            try {
                ctx.contentResolver.openFileDescriptor(uri,"r")!!.use { fd ->
                    android.graphics.pdf.PdfRenderer(fd).use { assertEquals(1,it.pageCount) }
                }
            } finally { if (probe == null) ctx.contentResolver.delete(uri,null,null) }
        } finally {
            if(previous==null)ScanSyncCopies.disable(ctx) else ScanSyncCopies.enableAfterConsent(ctx,tree(previous))
            image.recycle();file.delete();activity.close()
        }
    }
}
