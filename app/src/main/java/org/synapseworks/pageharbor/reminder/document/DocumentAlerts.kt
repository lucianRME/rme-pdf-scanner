package org.synapseworks.pageharbor.reminder.document

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.room.withTransaction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.synapseworks.pageharbor.library.LibraryDatabase
import java.time.LocalDate
import java.time.ZoneId

internal object DocumentAlerts {
    const val CHANNEL = "document-dates"
    const val ID = 7241
    const val ACTION = "org.synapseworks.pageharbor.DOCUMENT_DATE_DUE"

    fun enabled(context: Context): Boolean {
        val manager = context.getSystemService(NotificationManager::class.java)
        return manager.areNotificationsEnabled() && manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    suspend fun reconcile(context: Context, deliver: Boolean = false) {
        val db = LibraryDatabase.get(context)
        val manager = context.getSystemService(NotificationManager::class.java)
        val alarms = context.getSystemService(AlarmManager::class.java)
        val intent = Intent(context, DocumentReminderReceiver::class.java).setAction(ACTION)
        db.withTransaction {
            val dao = db.documentReminders()
            var clock = dao.clock()
            if (clock.deliveredCount == 0L) manager.cancel(ID)
            if (clock.nextDay != null) {
                manager.createNotificationChannel(NotificationChannel(CHANNEL, "Document reminders", NotificationManager.IMPORTANCE_DEFAULT))
            }
            val zone = ZoneId.systemDefault()
            val now = System.currentTimeMillis()
            val due = clock.nextDay
            if (deliver && due != null && ReminderDates.alertAt(due, zone) <= now && enabled(context)) {
                val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return@withTransaction
                val notification = Notification.Builder(context, CHANNEL)
                    .setSmallIcon(android.R.drawable.ic_popup_reminder)
                    .setContentTitle("Document reminder")
                    .setContentText("Open RME to review your reminders.")
                    .setVisibility(Notification.VISIBILITY_SECRET)
                    .setAutoCancel(true)
                    .setContentIntent(PendingIntent.getActivity(context, ID, launch, PendingIntent.FLAG_IMMUTABLE))
                    .build()
                try {
                    manager.notify(ID, notification)
                    val today = LocalDate.now(zone).toEpochDay()
                    dao.markDelivered(if (ReminderDates.alertAt(today, zone) <= now) today else today - 1)
                    clock = dao.clock()
                } catch (_: SecurityException) {
                    // Permission can be revoked between the check and the post. Keep the date pending.
                }
            }
            val next = clock.nextDay
            if (next != null && enabled(context)) {
                val alarm = PendingIntent.getBroadcast(context, ID, intent, PendingIntent.FLAG_IMMUTABLE)
                alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, ReminderDates.alertAt(next, zone), alarm)
            } else {
                PendingIntent.getBroadcast(context, ID, intent, PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)
                    ?.let { alarms.cancel(it) }
            }
        }
    }
}

class DocumentReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in setOf(DocumentAlerts.ACTION, Intent.ACTION_BOOT_COMPLETED,
                NotificationManager.ACTION_APP_BLOCK_STATE_CHANGED, NotificationManager.ACTION_NOTIFICATION_CHANNEL_BLOCK_STATE_CHANGED,
                Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_MY_PACKAGE_REPLACED)) return
        val result = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try { DocumentAlerts.reconcile(context.applicationContext, deliver = intent.action == DocumentAlerts.ACTION) }
            finally { result.finish() }
        }
    }
}
