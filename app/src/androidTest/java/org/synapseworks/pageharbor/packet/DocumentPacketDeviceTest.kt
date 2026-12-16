package org.synapseworks.pageharbor.packet

import android.graphics.Bitmap
import android.graphics.Color
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.synapseworks.pageharbor.library.*
import org.synapseworks.pageharbor.workflow.workflowDigest

class DocumentPacketDeviceTest {
    private val instrument = InstrumentationRegistry.getInstrumentation()
    private val app = instrument.targetContext
    private val db = LibraryDatabase.get(app).libraryDao()
    private val packets = DocumentPackets(app)
    private val token = UUID.randomUUID().toString()
    private val a = "packet-a-" + token
    private val b = "packet-b-" + token
    private val root = LibraryFileStore(app).root
    private val made = mutableListOf<File>()
    private val titleA = "Packet receipt " + token.take(6)
    private val titleB = "Packet warranty " + token.take(6)

    private suspend fun seed(id: String, title: String, colors: List<Int>) {
        check(app.packageName.endsWith(".phase2test"))
        val folder = File(root,id)
        check(folder.mkdirs())
        val pages = colors.mapIndexed { index,color ->
            val file = File(folder,"page-" + index + ".jpg")
            val bitmap = Bitmap.createBitmap(240 + index * 40,320,Bitmap.Config.ARGB_8888)
            try {
                bitmap.eraseColor(color)
                file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG,95,it)) }
            } finally { bitmap.recycle() }
            made += file
            LibraryPageEntity(pageId=id+"-"+index,documentId=id,position=index,relativePath=file.relativeTo(root).path,
                contentType="image/jpeg",sourceCategory="TEST",width=240+index*40,height=320,sourceByteCount=file.length(),
                rotationDegrees=0,filterName="ORIGINAL",ocrText=null,ocrError=null,contentSha256=workflowDigest(file.inputStream()).first)
        }
        val now = System.currentTimeMillis()
        db.replaceDocument(LibraryDocumentEntity(documentId=id,title=title,createdAtMillis=now,modifiedAtMillis=now,
            pageCount=pages.size,folderId=null,thumbnailRelativePath=null,ocrStatus="NOT_INDEXED",libraryState="ACTIVE"),pages,"")
    }

    private suspend fun cleanup() {
        listOf(a,b).forEach { db.deleteDocument(it) }
        made.forEach { it.delete() }
        listOf(a,b).forEach { File(root,it).delete() }
    }

    @Test fun changedOrMissingSelectionRefusedAndSourcesPreserved() = runBlocking {
        try {
            seed(a,titleA,listOf(Color.RED,Color.BLUE))
            val selected = packets.options(a).map { it.ref() }
            val before = made.map { workflowDigest(it.inputStream()) }
            val old = db.document(a)!!
            db.replaceDocument(old,db.pages(a).map { it.copy(rotationDegrees=90) },"")
            try { packets.prepare(selected); fail("Stale pages must be reselected") } catch (_: PacketChanged) {}
            val revised = packets.options(a).map { it.ref() }
            val frozen = packets.prepare(revised)
            try {
                val source = packets.library.thumbnailUri(db.pages(a).first().relativePath)!!
                try { packets.save(frozen,source) { true }; fail("Private source destination accepted") } catch (_: PacketDestinationUnavailable) {}
                val rootUri = android.provider.DocumentsContract.buildDocumentUri(app.packageName+".m05documents","root")
                val target = requireNotNull(android.provider.DocumentsContract.createDocument(app.contentResolver,rootUri,"application/pdf","packet.pdf"))
                try {
                    var allowedChecks = 0
                    try {
                        packets.save(frozen,target) { ++allowedChecks < 5 }
                        fail("Interrupted copy reported success")
                    } catch (_: kotlinx.coroutines.CancellationException) {}
                    app.contentResolver.openFileDescriptor(target,"r")!!.use { assertEquals(0L,it.statSize) }
                    packets.save(frozen,target) { true }
                    val exported = workflowDigest(requireNotNull(app.contentResolver.openInputStream(target)))
                    assertEquals(workflowDigest(frozen.file.inputStream()),exported)
                    try { packets.save(frozen,target) { true }; fail("Existing packet overwritten") } catch (_: PacketDestinationUnavailable) {}
                    assertEquals(exported,workflowDigest(requireNotNull(app.contentResolver.openInputStream(target))))
                } finally { android.provider.DocumentsContract.deleteDocument(app.contentResolver,target) }
                db.trashSavedDocument(a,System.currentTimeMillis())
                try { packets.prepare(revised); fail("Trashed source accepted") } catch (_: PacketChanged) {}
                assertEquals(before,made.map { workflowDigest(it.inputStream()) })
            } finally { frozen.file.delete() }
        } finally { cleanup() }
    }

    private fun find(name: String, match: (AccessibilityNodeInfo)->Boolean): AccessibilityNodeInfo {
        fun search(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
            if (match(node)) return node
            for (i in 0 until node.childCount) node.getChild(i)?.let { child -> search(child)?.let { return it } }
            return null
        }
        val end = SystemClock.elapsedRealtime()+15000
        while (SystemClock.elapsedRealtime()<end) {
            val root = instrument.uiAutomation.rootInActiveWindow
            if (root != null && (root.packageName == app.packageName || root.packageName.toString().endsWith(".documentsui"))) {
                search(root)?.let { return it }
            }
            SystemClock.sleep(125)
        }
        throw AssertionError("Control unavailable: " + name + ". Foreground: " + instrument.uiAutomation.rootInActiveWindow?.packageName)
    }

    private fun node(label: String) = find(label) { it.text?.toString() == label || it.contentDescription?.toString() == label }
    private fun click(label: String) {
        node(label)
        instrument.uiAutomation.waitForIdle(160,5000)
        val matched = find("enabled " + label) { item ->
            (item.text?.toString() == label || item.contentDescription?.toString() == label) &&
                generateSequence(item) { it.parent }.any { it.isClickable && it.isEnabled }
        }
        val target = generateSequence(matched) { it.parent }.first { it.isClickable && it.isEnabled }
        if (!target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            // Rows are reindexed after removal. Fetch the current bounds and perform a real tap.
            val bounds = android.graphics.Rect()
            node(label).getBoundsInScreen(bounds)
            check(!bounds.isEmpty)
            val start = SystemClock.uptimeMillis()
            for (action in listOf(android.view.MotionEvent.ACTION_DOWN,android.view.MotionEvent.ACTION_UP)) {
                val e = android.view.MotionEvent.obtain(start,SystemClock.uptimeMillis(),action,bounds.exactCenterX(),bounds.exactCenterY(),0)
                try {
                    e.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
                    assertTrue(label,instrument.uiAutomation.injectInputEvent(e,true))
                } finally { e.recycle() }
            }
        }
    }

    @Test fun selectReviewReorderRemoveCancelAndSave() = runBlocking {
        val draft = PacketDraft(app)
        val previous = draft.read()
        val outputName = "rme-packet-test-" + token + ".pdf"
        try {
            seed(a,titleA,listOf(Color.RED,Color.BLUE)); seed(b,titleB,listOf(Color.GREEN,Color.YELLOW))
            val rows = listOf(db.pages(a),db.pages(b))
            val docs = listOf(db.document(a),db.document(b))
            val before = made.map { workflowDigest(it.inputStream()) }
            draft.write(emptyList())
            app.startActivity(app.packageManager.getLaunchIntentForPackage(app.packageName)!!)
            click("Documents"); click("Document packet")
            click(titleA+" · 2 pages"); click("Add page 1"); click("Add page 2")
            click("Choose another document"); click(titleB+" · 2 pages"); click("Add page 1")
            click("Arrange packet (3)")
            click("Remove packet page 1")
            node("1. "+titleA+" · Page 2")
            node("2. "+titleB+" · Page 1")
            click("Up packet page 2")
            node("1. "+titleB+" · Page 1")
            val expected = listOf(b+"-0",a+"-1")
            assertEquals(expected,draft.read().map { it.pageId })
            click("Close"); click("Document packet")
            click("Review PDF"); node("Packet page 1 of 2 · "+titleB+" · Page 1"); node("Packet PDF preview")
            click("Next"); node("Packet page 2 of 2 · "+titleA+" · Page 2"); node("Packet PDF preview")
            click("Save separate PDF")
            find("Android Save") { it.isEditable && it.packageName.toString().endsWith(".documentsui") }
            instrument.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
            node("Save separate PDF")
            assertEquals(expected,draft.read().map { it.pageId })
            click("Save separate PDF")
            val field = find("file name") { it.isEditable && it.packageName.toString().endsWith(".documentsui") }
            assertTrue(field.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT,android.os.Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,outputName)
            }))
            val save = find("system Save") { it.isEnabled && it.isClickable && it.text?.toString().equals("Save",true) }
            assertTrue(save.performAction(AccessibilityNodeInfo.ACTION_CLICK))
            node("Packet PDF saved.")
            assertEquals(expected,draft.read().map { it.pageId })
            assertEquals(before,made.map { workflowDigest(it.inputStream()) })
            assertEquals(rows,listOf(db.pages(a),db.pages(b)))
            assertEquals(docs,listOf(db.document(a),db.document(b)))
            // The host independently renders this uniquely named synthetic export and removes it afterwards.
            instrument.sendStatus(0,android.os.Bundle().apply { putString("packet_test_export",outputName) })
        } finally { draft.write(previous); cleanup() }
    }
}
