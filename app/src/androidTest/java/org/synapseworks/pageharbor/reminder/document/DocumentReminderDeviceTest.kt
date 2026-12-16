package org.synapseworks.pageharbor.reminder.document

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.synapseworks.pageharbor.library.*
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID

class DocumentReminderDeviceTest {
    private val instrument = InstrumentationRegistry.getInstrumentation()
    private val context = instrument.targetContext
    private val db = LibraryDatabase.get(context)
    private val store = DocumentReminderStore(db,null)
    private val id = UUID.randomUUID().toString()
    private val title = "Warranty test " + id.take(6)
    private val line = "Warranty ends: 03/04/2039"

    private suspend fun seed(ocr: String, fixture: String = id) {
        val now = System.currentTimeMillis()
        db.libraryDao().replaceDocument(
            LibraryDocumentEntity(documentId=fixture,title="Warranty test " + fixture.take(6),createdAtMillis=now,modifiedAtMillis=now,pageCount=1,
                folderId=null,thumbnailRelativePath=null,ocrStatus="INDEXED",libraryState="ACTIVE"),
            listOf(LibraryPageEntity(pageId=fixture+"-p",documentId=fixture,position=0,relativePath=fixture+".jpg",
                contentType="image/jpeg",sourceCategory="TEST",width=1,height=1,sourceByteCount=1,
                rotationDegrees=0,filterName="ORIGINAL",ocrText=ocr,ocrError=null,contentSha256="1".repeat(64))),"")
    }

    private fun find(label: String, predicate: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo {
        fun search(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
            if (predicate(node)) return node
            return (0 until node.childCount).firstNotNullOfOrNull { node.getChild(it)?.let(::search) }
        }
        val end = SystemClock.elapsedRealtime() + 15000
        while (SystemClock.elapsedRealtime() < end) {
            val root = instrument.uiAutomation.rootInActiveWindow
            if (root?.packageName == context.packageName) search(root)?.let { return it }
            SystemClock.sleep(120)
        }
        val root = instrument.uiAutomation.rootInActiveWindow
        val visible = mutableSetOf<String>()
        val markers = setOf("Document reminders","From saved text","Review date","Done","Choose date","Discard changes",
            "Confirm reminder","Cancel reminder","Home","Saved reminders","Change date")
        fun inspect(node: AccessibilityNodeInfo) {
            if (node.text?.toString() in markers) visible += node.text.toString()
            for (i in 0 until node.childCount) node.getChild(i)?.let(::inspect)
        }
        if (root?.packageName == context.packageName) inspect(root)
        throw AssertionError("Could not find " + label + " in reminder workflow. Foreground " + root?.packageName + ", visible controls " + visible)
    }

    private fun text(value: String) = find(value) { it.text?.toString() == value || it.contentDescription?.toString() == value }
    private fun click(label: String) {
        text(label)
        instrument.uiAutomation.waitForIdle(200, 5000)
        // The date edit can replace the disabled button after the first hierarchy read.
        // Reacquire its clickable parent until dispatch succeeds, never repeat an accepted click.
        val deadline = SystemClock.elapsedRealtime() + 5000
        do {
            var node = text(label)
            while (!node.isClickable) node = requireNotNull(node.parent)
            if (node.isEnabled && node.isVisibleToUser &&
                node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return
            SystemClock.sleep(120)
        } while (SystemClock.elapsedRealtime() < deadline)
        fail("No enabled reminder action for " + label)
    }

    @Test fun reviewCorrectReopenAndCancelThroughLibrary() = runBlocking {
        assumeTrue(context.packageName.endsWith(".phase2test"))
        assumeTrue("Grant notifications to isolated test app for the UI journey", DocumentAlerts.enabled(context))
        val date = LocalDate.now().plusDays(8)
        try {
            seed("Purchased: 2020-01-03\n" + line)
            context.startActivity(context.packageManager.getLaunchIntentForPackage(context.packageName)!!)
            fun open() { click("More actions for " + title); click("Document reminders"); text(line); click("Review date") }
            open()
            val edit = find("blank date field") { it.isEditable }
            assertTrue(edit.text.isNullOrBlank() || edit.text.toString().contains("YYYY-MM-DD"))
            click("Discard changes")
            assertTrue(store.reminders.forDocument(id).first().isEmpty())
            click("Review date")
            val input = find("date field") { it.isEditable }
            assertTrue(input.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,date.toString())
            }))
            click("Confirm reminder")
            text("Change date")
            assertEquals(date.toEpochDay(),store.reminders.find(id+"-p",line)!!.day)
            click("Done")
            click("More actions for " + title)
            click("Document reminders")
            text(line)
            click("Cancel reminder")
            text("Review date")
            assertTrue(store.reminders.forDocument(id).first().isEmpty())
            click("Done")
        } finally { db.libraryDao().deleteDocument(id); DocumentAlerts.reconcile(context) }
    }

    @Test fun staleTextChangeCancellationAndRecycle() = runBlocking {
        try {
            val today = LocalDate.now()
            seed(line)
            val stale = store.suggestions(id).single()
            seed("Renewal date: " + today.plusDays(50))
            assertFalse(store.confirm(id,stale,today,null))
            val fresh = store.suggestions(id).single()
            assertFalse(store.confirm(id,fresh,today.minusDays(1),null))
            assertTrue(store.confirm(id,fresh,today.plusDays(10),null))
            val first = store.reminders.find(fresh.pageId,fresh.line)!!
            assertTrue(store.confirm(id,fresh,today.plusDays(12),first))
            assertFalse(store.cancel(first))
            db.libraryDao().trashSavedDocument(id,System.currentTimeMillis())
            assertNull(store.reminders.find(fresh.pageId,fresh.line))
        } finally { db.libraryDao().deleteDocument(id) }
    }

    @Test fun permissionOffRetainsConfirmedDateWithoutPosting() = runBlocking {
        assumeTrue(context.packageName.endsWith(".phase2test"))
        assumeTrue("Run with notifications disabled", !DocumentAlerts.enabled(context))
        try {
            seed(line)
            val date = LocalDate.now()
            val item = store.suggestions(id).single()
            assertTrue(store.confirm(id,item,date,null))
            DocumentAlerts.reconcile(context,deliver=true)
            assertFalse(store.reminders.find(item.pageId,item.line)!!.delivered)
            assertTrue(context.getSystemService(NotificationManager::class.java).activeNotifications.none { it.id == DocumentAlerts.ID })
        } finally { db.libraryDao().deleteDocument(id); DocumentAlerts.reconcile(context) }
    }

    // Run in two instrumentation processes with a host force-stop and normal launch between them.
    @Test fun confirmedDateSurvivesRestart() = runBlocking {
        val args = InstrumentationRegistry.getArguments()
        val stage = args.getString("reminderRestartStage")
        assumeTrue(stage in setOf("prepare","verify"))
        val stableId = UUID.fromString(args.getString("reminderRestartToken")).toString()
        val page = stableId + "-p"
        val due = LocalDate.now().plusYears(1)
        val evidence = "Renewal date: " + due
        if (stage == "prepare") {
            seed(evidence,stableId)
            val item = store.suggestions(stableId).single()
            assertTrue(store.confirm(stableId,item,due,null))
            DocumentAlerts.reconcile(context)
        } else try {
            assertEquals(due.toEpochDay(), store.reminders.find(page,evidence)!!.day)
            context.startActivity(context.packageManager.getLaunchIntentForPackage(context.packageName)!!)
            val entry = find("Home reminder list") { it.text?.startsWith("Document reminders (") == true }
            click(entry.text.toString())
            val saved = text(due.toString() + " · Warranty test " + stableId.take(6) + " · Renewal")
            click(saved.text.toString())
            text(evidence)
            click("Cancel reminder")
            val end = SystemClock.elapsedRealtime() + 5000
            while (store.reminders.find(page,evidence) != null && SystemClock.elapsedRealtime() < end) kotlinx.coroutines.delay(50)
            assertNull(store.reminders.find(page,evidence))
        } finally { db.libraryDao().deleteDocument(stableId); DocumentAlerts.reconcile(context) }
        Unit
    }

    @Test fun realAlarmPostsGenericNotificationAndCancellationClearsIt() = runBlocking {
        verifyScheduledReminder(store) {}
    }

    internal suspend fun verifyScheduledReminder(
        reminderStore: DocumentReminderStore,
        afterConfirmation: () -> Unit
    ) {
        assumeTrue(context.packageName.endsWith(".phase2test"))
        assumeTrue("Grant notifications to isolated test app", DocumentAlerts.enabled(context))
        val manager = context.getSystemService(NotificationManager::class.java)
        val today = LocalDate.now()
        try {
            seed("Renewal date: " + today)
            val item = reminderStore.suggestions(id).single()
            assertTrue(reminderStore.confirm(id,item,today,null))
            afterConfirmation()
            // Before the local delivery hour, simulate a missed day without moving the device clock.
            if (LocalTime.now().hour < 9) {
                val row = reminderStore.reminders.find(item.pageId,item.line)!!
                reminderStore.reminders.put(row.copy(day=today.minusDays(1).toEpochDay()))
            }
            DocumentAlerts.reconcile(context)
            val end = SystemClock.elapsedRealtime() + 100000
            while (reminderStore.reminders.find(item.pageId,item.line)?.delivered != true && SystemClock.elapsedRealtime() < end) {
                kotlinx.coroutines.delay(250)
            }
            assertTrue("Android must invoke the alarm receiver",reminderStore.reminders.find(item.pageId,item.line)!!.delivered)
            val alert = manager.activeNotifications.single { it.id == DocumentAlerts.ID }.notification
            assertEquals("Document reminder",alert.extras.getCharSequence(Notification.EXTRA_TITLE))
            assertEquals("Open RME to review your reminders.",alert.extras.getCharSequence(Notification.EXTRA_TEXT))
            assertEquals(Notification.VISIBILITY_SECRET,alert.visibility)
            assertTrue(reminderStore.cancel(reminderStore.reminders.find(item.pageId,item.line)!!))
            DocumentAlerts.reconcile(context)
            if (reminderStore.reminders.clock().deliveredCount == 0L) assertTrue(manager.activeNotifications.none { it.id == DocumentAlerts.ID })
        } finally { db.libraryDao().deleteDocument(id); DocumentAlerts.reconcile(context) }
    }
}
