package org.synapseworks.pageharbor.premium

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import android.provider.DocumentsContract
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.content.edit
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.synapseworks.pageharbor.library.*
import org.synapseworks.pageharbor.library.paperwork.PaperworkStore
import org.synapseworks.pageharbor.packet.*
import org.synapseworks.pageharbor.reminder.document.DocumentReminderStore
import org.synapseworks.pageharbor.workflow.workflowDigest

class FoundingOfferDeviceTest {
    private val instrument = InstrumentationRegistry.getInstrumentation()
    private val app = instrument.targetContext
    private lateinit var offer: FoundingOffer
    private val prefsToRestore = mutableMapOf<String,Map<String,*>>()
    private fun prefs(name: String) = app.getSharedPreferences(name,Context.MODE_PRIVATE)
    private fun day(n: Int) {
        prefs("founding-test-clock").edit { putLong("day",offer.campaign.launch.plusDays(n-1L).toEpochDay()) }
    }

    @Before fun cleanPilot() {
        Assume.assumeTrue(app.packageName.endsWith(".phase2test") && foundingOffer(app)?.testCheckoutAvailable == true)
        offer = requireNotNull(foundingOffer(app))
        for (name in listOf("founding-test-clock","founding-test-access","founding-test-receipts",
                "founding-library-" + offer.campaign.launch,"document-packet-draft")) {
            prefsToRestore[name] = prefs(name).all.toMap()
            prefs(name).edit { clear() }
        }
        day(1)
    }

    @After fun restorePriorState() {
        prefsToRestore.forEach { (name,values) -> prefs(name).edit {
            clear()
            values.forEach { (k,v) -> when(v) {
                is String -> putString(k,v)
                is Long -> putLong(k,v)
                is Boolean -> putBoolean(k,v)
                else -> error("Unexpected pilot preference")
            } }
        } }
    }

    private fun node(label: String, button: Boolean = false): AccessibilityNodeInfo {
        fun visit(n: AccessibilityNodeInfo): AccessibilityNodeInfo? {
            if (n.text?.toString() == label || n.contentDescription?.toString() == label) {
                if (!button) return n
                generateSequence(n) { it.parent }.firstOrNull { it.isClickable && it.isEnabled }?.let { return it }
            }
            for (i in 0 until n.childCount) n.getChild(i)?.let { visit(it)?.let { found -> return found } }
            return null
        }
        val end = SystemClock.elapsedRealtime()+12000
        while (SystemClock.elapsedRealtime()<end) {
            val root = instrument.uiAutomation.rootInActiveWindow
            if (root?.packageName == app.packageName) visit(root)?.let { return it }
            SystemClock.sleep(120)
        }
        throw AssertionError("Missing founding-offer control: "+label)
    }

    private fun click(label: String) {
        node(label,true)
        instrument.uiAutomation.waitForIdle(200,5000)
        assertTrue(label,node(label,true).performAction(AccessibilityNodeInfo.ACTION_CLICK))
    }

    @Test fun enrollmentDiscountCancellationUnlockAndRestoreThroughMore() {
        app.startActivity(app.packageManager.getLaunchIntentForPackage(app.packageName)!!)
        click("More"); click("Founding premium")
        assertEquals(OfferStage.JOIN,offer.stage())
        click("Restore test purchase"); node("No test purchase to restore.")
        click("Join free preview"); node("Free preview active"); click("Done")
        day(60); click("Founding premium"); node("Free preview active"); click("Done")
        day(61); click("Founding premium"); node("Founder discount")
        click("Test unlock · €9.99"); click("Cancel")
        assertEquals(OfferStage.FOUNDER,offer.stage())
        click("Test unlock · €9.99"); click("Confirm test unlock"); node("Premium unlocked on this test installation."); click("Done")
        assertEquals("FOUNDER",prefs("founding-test-receipts").getString("unlock",null))
        day(91)
        assertEquals(OfferStage.OWNED,offer.stage())
        prefs("founding-test-access").edit { clear() }
        click("Founding premium"); node("Regular offer")
        click("Restore test purchase"); node("Test unlock restored.")
        assertEquals(OfferStage.OWNED,offer.stage())
    }

    @Test fun lateEnrollmentRollbackAndStalePriceAreRefused() {
        day(31); assertFalse(offer.join())
        day(30); assertFalse(offer.join())
        day(61); assertEquals(UnlockResult.OFFER_CHANGED, offer.confirm(UnlockPrice.FOUNDER))
        day(91); assertEquals(UnlockResult.OFFER_CHANGED, offer.confirm(UnlockPrice.FOUNDER))
        assertEquals(UnlockResult.UNLOCKED, offer.confirm(UnlockPrice.REGULAR))
        assertEquals("REGULAR",prefs("founding-test-receipts").getString("unlock",null))
    }

    @Test fun pendingCompletionOfflineAndRefundThroughRestore() {
        day(91)
        val receipts = prefs("founding-test-receipts")
        receipts.edit {
            putString("unlock", UnlockPrice.FOUNDER.name)
            putBoolean("pending", true)
        }
        app.startActivity(app.packageManager.getLaunchIntentForPackage(app.packageName)!!)
        click("More"); click("Founding premium")
        click("Restore test purchase"); node("Test purchase pending. Check again after it completes.")
        click("Test unlock · €14.99"); click("Confirm test unlock")
        assertEquals(OfferStage.REGULAR, offer.stage())
        assertEquals("FOUNDER", receipts.getString("unlock", null))

        receipts.edit { remove("pending") }
        click("Restore test purchase"); node("Test unlock restored.")
        assertEquals(OfferStage.OWNED, offer.stage())
        receipts.edit { clear(); putBoolean("unavailable", true) }
        click("Restore test purchase"); node("Couldn’t check purchases. Try again later.")
        assertEquals(OfferStage.OWNED, offer.stage())
        receipts.edit { clear() }
        click("Restore test purchase"); node("No test purchase to restore.")
        assertEquals(OfferStage.REGULAR, offer.stage())

        receipts.edit { putBoolean("unavailable", true) }
        assertEquals(UnlockResult.UNAVAILABLE, offer.confirm(UnlockPrice.REGULAR))
        assertFalse(receipts.contains("unlock"))
    }

    @Test fun confirmedReminderFiresAfterFreePreviewEnds() = runBlocking {
        assertTrue(offer.join())
        val reminderStore = DocumentReminderStore(LibraryDatabase.get(app), offer)
        org.synapseworks.pageharbor.reminder.document.DocumentReminderDeviceTest().verifyScheduledReminder(reminderStore) {
            day(61)
            assertEquals(OfferStage.FOUNDER, offer.stage())
        }
    }

    @Test fun expiryRetainsLibrarySavedRemindersLinksDraftAndPdf() = runBlocking {
        val db = LibraryDatabase.get(app)
        val dao = db.libraryDao()
        val docs = DocumentPackets(app)
        val reminders = DocumentReminderStore(db,offer)
        val links = PaperworkStore(db,offer)
        val draft = PacketDraft(app)
        val token = UUID.randomUUID().toString()
        val ids = listOf("receipt-"+token,"warranty-"+token)
        val files = mutableListOf<File>()
        val directories = mutableListOf<File>()
        val outputs = mutableListOf<android.net.Uri>()
        suspend fun blocked(action: suspend () -> Unit) {
            try { action(); fail("New premium work accepted after expiry") } catch (_: PreviewRequired) {}
        }
        try {
            val root = LibraryFileStore(app).root
            for ((i,id) in ids.withIndex()) {
                val folder = File(root,id); check(folder.mkdirs()); directories += folder
                val file = File(folder,"page.jpg"); files += file
                val bitmap = Bitmap.createBitmap(96,128,Bitmap.Config.ARGB_8888)
                try {
                    bitmap.eraseColor(if (i==0) android.graphics.Color.BLUE else android.graphics.Color.GREEN)
                    file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG,95,it)) }
                } finally { bitmap.recycle() }
                val text = (if (i==0) "Receipt" else "Warranty")+"\nSerial: RME-"+token.take(8)+"21\nRenewal date: 2039-03-02"
                dao.replaceDocument(LibraryDocumentEntity(documentId=id,title=id,createdAtMillis=1,modifiedAtMillis=1,pageCount=1,
                    folderId=null,thumbnailRelativePath=null,ocrStatus="INDEXED",libraryState="ACTIVE"),
                    listOf(LibraryPageEntity(pageId=id+"p",documentId=id,position=0,relativePath=file.relativeTo(root).path,
                        contentType="image/jpeg",sourceCategory="TEST",width=96,height=128,sourceByteCount=file.length(),
                        rotationDegrees=0,filterName="ORIGINAL",ocrText=text,ocrError=null,contentSha256=workflowDigest(file.inputStream()).first)),"")
            }
            val first = docs.options(ids[0]).single().ref()
            val other = docs.options(ids[1]).single().ref()
            val evidence = reminders.suggestions(ids[0]).single()
            val newEvidence = reminders.suggestions(ids[1]).single()
            val match = links.review(ids[0]).suggestions.single { it.otherId==ids[1] }
            val date = LocalDate.now().plusWeeks(2)
            val hashes = files.map { workflowDigest(it.inputStream()) }
            val rows = ids.map { dao.pages(it) }
            assertTrue(offer.join())
            assertTrue(reminders.confirm(ids[0],evidence,date,null))
            assertTrue(links.confirm(match))
            draft.write(listOf(first))

            suspend fun export(): android.net.Uri {
                val packet = docs.prepare(draft.read())
                try {
                    val parent = DocumentsContract.buildDocumentUri(app.packageName+".m05documents","root")
                    val target = requireNotNull(DocumentsContract.createDocument(app.contentResolver,parent,"application/pdf","synthetic.pdf"))
                    outputs += target
                    docs.save(packet,target) { true }
                    return target
                } finally { packet.file.delete() }
            }
            fun digest(uri: android.net.Uri) = workflowDigest(requireNotNull(app.contentResolver.openInputStream(uri)))
            val prior = export()
            val priorHash = digest(prior)
            day(61)
            assertEquals(OfferStage.FOUNDER,offer.stage())
            for (id in ids) assertTrue(docs.library.openDocument(id) is LibraryResult.Success)
            val saved = requireNotNull(reminders.reminders.find(first.pageId,evidence.line))
            assertEquals(date.toEpochDay(),saved.day)
            assertTrue(reminders.confirm(ids[0],evidence,date.plusDays(1),saved))
            assertTrue(links.review(ids[0]).linked.any { it.id==ids[1] })
            blocked { reminders.confirm(ids[1],newEvidence,date,null) }
            blocked { draft.write(listOf(first,other)) }
            assertEquals(listOf(first),draft.read())
            assertTrue(digest(export()).second>0L)
            assertEquals(priorHash,digest(prior))
            links.unlink(ids[0],ids[1]); blocked { links.confirm(match) }
            assertTrue(reminders.cancel(requireNotNull(reminders.reminders.find(first.pageId,evidence.line))))
            assertNull(reminders.reminders.find(first.pageId,evidence.line))
            assertEquals(rows,ids.map { dao.pages(it) })
            assertEquals(hashes,files.map { workflowDigest(it.inputStream()) })
        } finally {
            outputs.forEach { DocumentsContract.deleteDocument(app.contentResolver,it) }
            ids.forEach { dao.deleteDocument(it) }
            files.forEach { it.delete() }
            directories.forEach { it.delete() }
        }
    }
}
