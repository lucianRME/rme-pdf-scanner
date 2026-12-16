package org.synapseworks.pageharbor.quickactions

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import org.synapseworks.pageharbor.MainActivity
import org.synapseworks.pageharbor.R

internal fun QuickScan.intent(context: Context) =
    Intent(context, MainActivity::class.java).setAction(action(context.packageName))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)

internal fun QuickScan.entryIntent(context: Context) =
    intent(context).setClass(context, ScanEntryActivity::class.java)

internal fun Intent.quickScan(context: Context, target: Class<*> = MainActivity::class.java): QuickScan? {
    if (component != ComponentName(context, target) ||
        data != null || type != null || clipData != null || selector != null ||
        flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
    ) return null
    // Deliberately never read extras, URIs or output destinations.
    return QuickScan.parse(context.packageName, action)
}

// Static launcher shortcuts force CLEAR_TASK. Dynamic entries keep the current scanner task alive.
internal fun publishScanShortcuts(context: Context) {
    val manager = context.getSystemService(ShortcutManager::class.java) ?: return
    try {
        val installed = manager.dynamicShortcuts.associateBy { it.id }
        val scans = QuickScan.entries.take(manager.maxShortcutCountPerActivity)
        if (scans.all { scan ->
                val entry = installed[scan.id]
                entry?.intent?.action == scan.action(context.packageName) &&
                    entry.intent?.component == ComponentName(context, ScanEntryActivity::class.java) &&
                    entry.shortLabel == context.getString(scan.label) && entry.rank == scan.ordinal
            } || manager.isRateLimitingActive
        ) return
        manager.addDynamicShortcuts(scans.map { scan ->
            ShortcutInfo.Builder(context, scan.id)
                .setShortLabel(context.getString(scan.label))
                .setIcon(Icon.createWithResource(context, scan.icon))
                .setRank(scan.ordinal)
                .setIntent(scan.entryIntent(context))
                .build()
        })
    } catch (_: IllegalStateException) {
        // Credential storage unavailable. Retry on the next launch.
    } catch (_: SecurityException) {
        // A managed profile may disallow launcher shortcuts.
    }
}

private val QuickScan.label get() = when (this) {
    QuickScan.DOCUMENT -> R.string.shortcut_document
    QuickScan.RECEIPT -> R.string.shortcut_receipt
    QuickScan.CARD -> R.string.shortcut_card
}

private val QuickScan.icon get() = when (this) {
    QuickScan.DOCUMENT -> R.drawable.quick_document
    QuickScan.RECEIPT -> R.drawable.quick_receipt
    QuickScan.CARD -> R.drawable.quick_card
}
