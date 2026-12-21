package org.synapseworks.pageharbor.ui.security

import android.view.WindowManager
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test
import org.synapseworks.pageharbor.MainActivity
import org.synapseworks.pageharbor.security.AppLockAuthenticationAvailability
import org.synapseworks.pageharbor.security.AppLockAuthenticationResult
import org.synapseworks.pageharbor.security.AppLockPhase
import org.synapseworks.pageharbor.security.AppLockViewModel
import org.synapseworks.pageharbor.security.AutoLockTimeout
import org.synapseworks.pageharbor.security.SharedPreferencesAppLockStateStore
import org.synapseworks.pageharbor.viewer.PdfViewerActivity

class AppLockWindowProtectionTest {
    @Test
    fun immediateViewerLockAppliesWhenOverviewTakesFocusBeforeStop() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        check(context.packageName.endsWith(".phase2test"))
        val store = SharedPreferencesAppLockStateStore(context)
        val original = store.read()
        try {
            store.write(original.copy(config = original.config.copy(enabled = true, autoLockTimeout = AutoLockTimeout.IMMEDIATELY)))
            ActivityScenario.launch(PdfViewerActivity::class.java).use { scenario ->
                InstrumentationRegistry.getInstrumentation().waitForIdleSync()
                scenario.onActivity { activity ->
                    check(activity.hasWindowFocus())
                    val lock = ViewModelProvider(activity)[AppLockViewModel::class.java]
                    val attempt = checkNotNull(lock.beginAuthentication(AppLockAuthenticationAvailability.AVAILABLE))
                    check(lock.onAuthenticationResult(attempt.id, AppLockAuthenticationResult.Success))
                    assertEquals(AppLockPhase.UNLOCKED, lock.state.value.phase)
                    activity.onWindowFocusChanged(false)
                    assertEquals(AppLockPhase.LOCKED, lock.state.value.phase)
                }
            }
        } finally {
            store.write(original)
        }
    }

    @Test
    fun secureWindowFollowsPersistedAppLockSettingAtLaunch() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        check(context.packageName.endsWith(".phase2test"))
        val store = SharedPreferencesAppLockStateStore(context)
        val original = store.read()
        try {
            listOf(false, true).forEach { enabled ->
                store.write(original.copy(config = original.config.copy(enabled = enabled)))
                ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                    scenario.onActivity { activity ->
                        val flags = activity.window.attributes.flags
                        assertEquals(
                            "FLAG_SECURE with App lock enabled=$enabled",
                            enabled,
                            flags and WindowManager.LayoutParams.FLAG_SECURE != 0,
                        )
                    }
                }
            }
        } finally {
            store.write(original)
        }
    }
}
