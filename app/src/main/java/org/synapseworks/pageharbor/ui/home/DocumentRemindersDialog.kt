package org.synapseworks.pageharbor.ui.home

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import org.synapseworks.pageharbor.premium.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.synapseworks.pageharbor.library.LibraryDatabase
import org.synapseworks.pageharbor.reminder.document.*
import org.synapseworks.pageharbor.ui.theme.*
import java.time.LocalDate

@Composable
internal fun HomeReminders(count: Int) {
    var list by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<SavedReminder?>(null) }
    RmeSecondaryButton(onClick = { list = true }) { Text("Document reminders (" + count + ")") }
    if (list) RmeModalBottomSheet(onDismissRequest = { list = false }) {
        val context = LocalContext.current.applicationContext
        val rows by remember(context) { LibraryDatabase.get(context).documentReminders().all() }.collectAsState(initial = emptyList())
        Text("Document reminders", Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.titleLarge)
        LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false)) {
            items(rows) { row ->
                RmeTextButton(onClick = { list = false; selected = row }) {
                    Text(LocalDate.ofEpochDay(row.reminder.day).toString() + " · " + row.title + " · " + ReminderKind.valueOf(row.reminder.kind).label)
                }
            }
        }
        RmeTextButton(onClick = { list = false }) { Text("Done") }
    }
    selected?.let { DocumentRemindersDialog(it.documentId, it.title) { selected = null } }
}

@Composable
internal fun DocumentRemindersDialog(id: String, title: String, close: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext
    val offer = remember(app) { foundingOffer(app) }
    var offerOpen by remember { mutableStateOf(false) }
    val store = remember(app) { DocumentReminderStore(LibraryDatabase.get(app),offer) }
    val scope = rememberCoroutineScope()
    val saved by remember(store,id) { store.reminders.forDocument(id) }.collectAsState(initial = emptyList())
    var suggestions by remember(id) { mutableStateOf<List<ReminderEvidence>?>(null) }
    var selected by remember(id) { mutableStateOf<ReminderEvidence?>(null) }
    var previous by remember(id) { mutableStateOf<DocumentReminder?>(null) }
    var date by remember(id) { mutableStateOf("") }
    var message by remember(id) { mutableStateOf<String?>(null) }
    var busy by remember(id) { mutableStateOf(false) }
    var generation by remember { mutableIntStateOf(0) }
    var enabled by remember { mutableStateOf(DocumentAlerts.enabled(app)) }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
        enabled = DocumentAlerts.enabled(app)
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        enabled = DocumentAlerts.enabled(app)
        scope.launch { DocumentAlerts.reconcile(app) }
    }
    LaunchedEffect(id,generation) {
        try { suggestions = store.suggestions(id) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { suggestions = emptyList(); message = "Couldn’t read saved text. Reopen reminders to retry." }
    }
    fun edit(item: ReminderEvidence, row: DocumentReminder?) {
        selected = item
        previous = row
        date = (row?.let { LocalDate.ofEpochDay(it.day) } ?: item.suggested)?.toString().orEmpty()
        message = null
    }
    fun save(action: suspend () -> Boolean, askPermission: Boolean = false) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                if (action()) {
                    selected = null
                    DocumentAlerts.reconcile(app)
                    enabled = DocumentAlerts.enabled(app)
                    if (askPermission && Build.VERSION.SDK_INT >= 33 &&
                        app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                        permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                    message = null
                } else {
                    selected = null
                    generation++
                    message = "The document or reminder changed. Review the date again."
                }
            } catch (e: CancellationException) { throw e }
            catch (_: PreviewRequired) { offerOpen = true }
            catch (_: Exception) { message = "Couldn’t update the reminder. Check the saved date and try again." }
            finally { busy = false }
        }
    }
    if (offerOpen && offer != null) {
        FoundingOfferSheet(offer) { offerOpen = false }
        return
    }
    RmeModalBottomSheet(onDismissRequest = close) {
        LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Text("Document reminders", style = MaterialTheme.typography.titleLarge); Text(title) }
            message?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
            val editing = selected
            if (editing != null) {
                item { Text(editing.kind.label + " · Page " + (editing.position + 1)); Text(editing.line) }
                item {
                    val parsed = ReminderDates.entered(date)
                    val valid = parsed != null && parsed >= LocalDate.now()
                    RmeTextField(date, { date = it }, singleLine = true, label = { Text("Reminder date (YYYY-MM-DD)") },
                        modifier = Modifier.fillMaxWidth())
                    var choosing by remember { mutableStateOf(false) }
                    RmeTextButton(onClick = { choosing = true }) { Text("Choose date") }
                    if (choosing) DisposableEffect(editing) {
                        val start = (parsed ?: LocalDate.now()).coerceAtLeast(LocalDate.now())
                        val picker = android.app.DatePickerDialog(context, { _, year, month, day ->
                            date = LocalDate.of(year, month + 1, day).toString()
                        }, start.year, start.monthValue - 1, start.dayOfMonth).apply {
                            datePicker.minDate = LocalDate.now().atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
                        }
                        picker.setOnDismissListener { choosing = false }
                        picker.show()
                        onDispose { picker.setOnDismissListener(null); picker.dismiss() }
                    }
                    Text(if (editing.suggested == null) "Check the original line and enter the date." else "Confirm or change the date shown above.")
                    Text("RME will remind you around 9 am local time. Android may delay delivery.")
                    if (date.isNotBlank() && !valid) Text("Enter today or a later date in YYYY-MM-DD format.")
                    RmePrimaryButton(enabled = !busy && valid, onClick = {
                        val old = previous
                        if (parsed != null) save({ store.confirm(id, editing, parsed, old) }, askPermission = true)
                    }) { Text("Confirm reminder") }
                    RmeTextButton(enabled = !busy, onClick = { selected = null }) { Text("Discard changes") }
                }
            } else {
                if (saved.isNotEmpty()) item { Text("Saved reminders", style = MaterialTheme.typography.titleMedium) }
                if (!enabled && saved.isNotEmpty()) item {
                    Text("Dates are saved. Notifications are off.")
                    RmeTextButton(onClick = { context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, app.packageName)) }) { Text("Notification settings") }
                }
                items(saved) { row ->
                    val r = row.reminder
                    val kind = ReminderKind.valueOf(r.kind)
                    OutlinedCard { Column(Modifier.padding(12.dp)) {
                        Text(kind.label + " · " + LocalDate.ofEpochDay(r.day) + " · Page " + (row.position + 1))
                        Text(r.sourceLine)
                        RmeTextButton(enabled = !busy, onClick = { edit(ReminderEvidence(r.pageId,row.position,kind,r.sourceLine,null),r) }) { Text("Change date") }
                        RmeTextButton(enabled = !busy, onClick = { save({ store.cancel(r) }) }) { Text("Cancel reminder") }
                    } }
                }
                val options = suggestions?.filter { s -> saved.none { it.reminder.pageId == s.pageId && it.reminder.sourceLine == s.line } }
                if (options == null) item { CircularProgressIndicator() }
                else if (options.isEmpty() && saved.isEmpty()) item { Text("No renewal or warranty-end dates found in the saved OCR pages checked.") }
                else if (options.isNotEmpty()) item { Text("From saved text", style = MaterialTheme.typography.titleMedium) }
                items(options.orEmpty()) { item ->
                    OutlinedCard { Column(Modifier.padding(12.dp)) {
                        Text(item.kind.label + " · Page " + (item.position + 1))
                        Text(item.line)
                        RmeTextButton(onClick = { edit(item,null) }) { Text("Review date") }
                    } }
                }
            }
        }
        RmeTextButton(onClick = close, modifier = Modifier.fillMaxWidth()) { Text("Done") }
    }
}
