package org.synapseworks.pageharbor

import org.synapseworks.pageharbor.privacy.R as PrivacyR
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.UiAutomation
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Rect
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.synapseworks.pageharbor.document.session.*

/** Host configures the display and service on a disposable device. */
class CaptureIntentAccessibilityTest {
    @Test fun savedEditorExposesIndependentAndTargetedCameraActions() {
        val args = InstrumentationRegistry.getArguments()
        val profile = args.getString("m90Layout") ?: return assumeTrue(false)
        val inst = InstrumentationRegistry.getInstrumentation()
        val app = inst.targetContext
        check(app.packageName.endsWith(".phase2test"))
        val auto = inst.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        auto.serviceInfo = auto.serviceInfo.apply {
            flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        }
        val withTalkBack = args.getString("talk") == "true"
        if (withTalkBack) {
            val manager = app.getSystemService(AccessibilityManager::class.java)
            assertTrue(manager.isTouchExplorationEnabled)
            assertTrue(manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_SPOKEN)
                .any { it.resolveInfo.serviceInfo.packageName == "com.google.android.marvin.talkback" })
        }
        fun control(label: String): AccessibilityNodeInfo {
            val deadline = SystemClock.elapsedRealtime() + 8_000
            while (SystemClock.elapsedRealtime() < deadline) {
                if (android.os.Build.VERSION.SDK_INT >= 34) auto.clearCache()
                val nodes = ArrayDeque(auto.windows.mapNotNull { it.root }.filter { it.packageName == app.packageName })
                while (nodes.isNotEmpty()) {
                    val node = nodes.removeFirst()
                    if (node.isVisibleToUser && (node.text?.toString() == label || node.contentDescription?.toString() == label)) {
                        var button: AccessibilityNodeInfo? = node
                        while (button != null && !button.isClickable) button = button.parent
                        if (button != null) return button
                    }
                    for (i in 0 until node.childCount) node.getChild(i)?.let(nodes::addLast)
                }
                SystemClock.sleep(120)
            }
            error("Missing control: $label")
        }
        fun click(label: String) {
            val node = control(label)
            val bounds = Rect().also(node::getBoundsInScreen)
            val minimum = 48 * app.resources.displayMetrics.density - 2
            assertTrue("Touch target $label $bounds", bounds.width() >= minimum && bounds.height() >= minimum)
            if (withTalkBack && !node.isAccessibilityFocused) {
                assertTrue(node.performAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS))
                assertTrue(node.refresh() && node.isAccessibilityFocused)
            }
            assertTrue(node.performAction(AccessibilityNodeInfo.ACTION_CLICK))
        }
        fun shot(name: String) {
            val image = requireNotNull(auto.takeScreenshot())
            try {
                File(app.getExternalFilesDir(null), "m90-$profile-$name.png").outputStream().use {
                    check(image.compress(Bitmap.CompressFormat.PNG, 100, it))
                }
            } finally { image.recycle() }
        }
        val file = File.createTempFile("capture-layout-", ".jpg", app.cacheDir)
        try {
            val bitmap = Bitmap.createBitmap(48, 64, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(android.graphics.Color.BLUE)
            file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it)) }
            bitmap.recycle()
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var new: String
                lateinit var add: String
                lateinit var camera: String
                lateinit var google: String
                lateinit var scanPages: String
                scenario.onActivity { activity ->
                    val config = activity.resources.configuration
                    assertEquals(args.getString("lang"), config.locales[0].language)
                    assertEquals(args.getString("font")!!.toFloat(), config.fontScale, .01f)
                    assertEquals(args.getString("dark") == "true", config.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES)
                    if (profile.startsWith("tablet")) assertTrue(config.smallestScreenWidthDp >= 600)
                    if (profile.startsWith("narrow")) assertTrue(config.screenWidthDp <= 360)
                    val page = DocumentPage(DocumentPageId(1), DocumentResource(Uri.fromFile(file).toString(),
                        DocumentResourceOwnership.USER_OR_EXTERNAL), DocumentSourceCategory.SCAN)
                    assertTrue(ViewModelProvider(activity)[PageHarborSessionViewModel::class.java].openLibraryDocument(
                        DocumentSession(listOf(page), libraryDocument = LibraryDocumentReference("layout", "Alpha"))))
                    new = activity.getString(PrivacyR.string.scan_new_document)
                    add = activity.getString(PrivacyR.string.document_action_add)
                    camera = activity.getString(PrivacyR.string.scan_camera)
                    google = activity.getString(PrivacyR.string.google_auto_scan)
                    scanPages = activity.getString(PrivacyR.string.capture_add_scan)
                }
                control(new)
                shot("saved")
                click(new)
                control(camera)
                control(google)
                shot("new")
                inst.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
                click(add)
                control(scanPages)
                control(google)
                shot("add")
                inst.sendStatus(2, Bundle().apply { putString("layout", "$profile; new=$new; add=$add; google=$google; talkBack=$withTalkBack") })
            }
        } finally { file.delete() }
    }
}
