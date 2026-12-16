package org.synapseworks.pageharbor.quickactions

import android.app.Activity
import android.app.ActivityManager
import android.content.ComponentName
import android.os.Bundle
import org.synapseworks.pageharbor.MainActivity

/**
 * Never reorder MainActivity above a permission prompt, document picker or specialist activity.
 * This private, no-display task finishes synchronously and forwards only a known action.
 */
class ScanEntryActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            val scan = intent.quickScan(this, ScanEntryActivity::class.java) ?: return
            val main = ComponentName(this, MainActivity::class.java)
            val manager = getSystemService(ActivityManager::class.java) ?: return
            for (task in manager.appTasks) {
                val info = task.taskInfo
                if (info.baseActivity == main && info.topActivity != main) {
                    task.moveToFront()
                    return
                }
            }
            startActivity(scan.intent(this))
        } catch (_: IllegalArgumentException) {
            // A task removed during inspection must not be relaunched behind the user's back.
        } finally {
            finish()
        }
    }
}
