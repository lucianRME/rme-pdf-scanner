package org.synapseworks.pageharbor.quality

import android.Manifest
import android.app.Instrumentation
import android.content.Intent
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.FileObserver
import android.os.Bundle
import android.os.SystemClock
import android.view.ViewGroup
import androidx.camera.view.PreviewView
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.view.descendants
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import org.junit.*
import org.synapseworks.pageharbor.MainActivity
import org.synapseworks.pageharbor.document.PdfSaveState
import org.synapseworks.pageharbor.document.capture.ContinuousCaptureViewModel

/** Explicit opt-in only. Use a disposable English review install facing a synthetic target. */
class ScanTimingTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private fun now() = SystemClock.elapsedRealtime()
    private fun report(label: String, start: Long) = inst.sendStatus(0, Bundle().apply {
        putLong("scan_ms_$label", now() - start)
    })

    private fun ready(batch: Boolean) {
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("syntheticCamera") == "yes")
        val pkg = inst.targetContext.packageName
        check(pkg.endsWith(".phase2test"))
        requireSyntheticCameraPermission(inst)
        val start = now()
        ui.runOnIdle { ui.activity.openContinuousCapture(singlePage = !batch) }
        ui.waitUntil(20000) {
            (ui.activity.window.decorView as ViewGroup).descendants.filterIsInstance<PreviewView>()
                .any { it.previewStreamState.value == PreviewView.StreamState.STREAMING }
        }
        report("stream", start)
        report("process_stream", android.os.Process.getStartElapsedRealtime())
    }

    @Test fun consecutive() {
        ready(true)
        val model = ui.runOnIdle { ViewModelProvider(ui.activity)[ContinuousCaptureViewModel::class.java] }
        repeat(8) { i ->
            val start = now()
            ui.onNodeWithTag("capture-shutter").assertIsEnabled().performClick()
            ui.waitUntil(20000) { model.state?.let { !it.busy && it.pages.size == i + 1 } == true }
            ui.onNodeWithTag("capture-shutter").assertIsEnabled()
            report("batch_$i", start)
        }
        ui.runOnIdle { ui.activity.cancelContinuousCapture() }
    }

    private fun captureToEditor(): Long {
        ready(false)
        // A filesystem boundary, not a sensor timestamp. Observe only this synthetic run.
        val owner = ui.runOnIdle {
            requireNotNull(ViewModelProvider(ui.activity)[ContinuousCaptureViewModel::class.java].state).owner
        }
        val runDir = File(inst.targetContext.cacheDir, "continuous-scans/$owner")
        check(runDir.isDirectory || runDir.mkdirs())
        val acquired = AtomicLong()
        @Suppress("DEPRECATION")
        val watcher = object : FileObserver(runDir.path, FileObserver.CLOSE_WRITE or FileObserver.MOVED_TO) {
            override fun onEvent(event: Int, path: String?) {
                if (path?.endsWith(".pending.jpg") == true) acquired.compareAndSet(0L, now())
            }
        }
        watcher.startWatching()
        val start = now()
        try {
            ui.onNodeWithTag("capture-shutter").assertIsEnabled().performClick()
            ui.waitUntil(30000) { ui.onAllNodesWithText("Review corners").fetchSemanticsNodes().isNotEmpty() }
        } finally {
            watcher.stopWatching()
        }
        val review = now()
        report("shutter_review", start)
        val written = acquired.get()
        if (written in start..review) inst.sendStatus(0, Bundle().apply {
            putLong("scan_ms_file_ready", written - start)
            putLong("scan_ms_file_review", review - written)
        })
        ui.onNodeWithText("Review corners").performClick()
        ui.waitUntil(30000) { ui.onAllNodes(hasTestTag("import-crop-keep") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        report("corners_ready", review)
        val keep = now()
        ui.onNodeWithTag("import-crop-keep").performClick()
        ui.waitUntil(30000) { ui.onAllNodesWithText("Save to RME").fetchSemanticsNodes().isNotEmpty() }
        report("keep_editor", keep)
        return start
    }

    @Test fun captureAndExportPdf() {
        val start = captureToEditor()
        val destination = File.createTempFile("scan-test", ".pdf", inst.targetContext.cacheDir)
        try {
            val activity = ui.activity
            ui.runOnIdle {
                // Supply only a local test destination. Use the actual production PDF writer.
                activity.replaceNormalOperationsForTest(onNormalPdfDestinationRequested = {})
                activity.chooseNormalPdfDestinationForTest()
                activity.deliverNormalPdfDestinationForTest(Uri.fromFile(destination))
            }
            ui.waitUntil(30000) { activity.normalPdfStateForTest() == PdfSaveState.Saved }
            report("pdf_saved", start)
            PdfRenderer(ParcelFileDescriptor.open(destination, ParcelFileDescriptor.MODE_READ_ONLY)).use {
                check(it.pageCount == 1)
            }
            inst.sendStatus(0, Bundle().apply { putLong("scan_pdf_bytes", destination.length()) })
        } finally { destination.delete() }
    }

    @Test fun saveAndPrepareShare() = saveAndShare(false)

    /** Only for the matched two-UID test installs. The host checks a fresh PDF after each run. */
    @Test fun sendToTestReceiver() {
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("syntheticReceiver") == "yes")
        saveAndShare(true)
    }

    @Suppress("DEPRECATION")
    private fun saveAndShare(deliver: Boolean) {
        val start = captureToEditor()
        ui.onNodeWithText("Save to RME").performClick()
        ui.onNode(hasText("Save to RME") and hasAnyAncestor(isDialog())).performClick()
        ui.waitUntil(30000) { ui.onAllNodesWithText("Save changes").fetchSemanticsNodes().isNotEmpty() }
        report("library", start)
        val target = AtomicReference<Intent>()
        val monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                val send = if (intent.action == Intent.ACTION_CHOOSER)
                    intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) else intent
                if (send?.action != Intent.ACTION_SEND) return null
                target.set(Intent(send))
                return Instrumentation.ActivityResult(0, null)
            }
        }
        inst.addMonitor(monitor)
        try {
            ui.runOnIdle { ui.activity.sharePdfForTest() }
            ui.waitUntil(30000) { target.get() != null }
            report("share_ready", start)
        } finally { inst.removeMonitor(monitor) }
        val send = requireNotNull(target.get())
        val uri = requireNotNull(send.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))
        check(uri.scheme == "content" && send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        if (deliver) {
            val returned = AtomicLong()
            val activity = ui.activity
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_PAUSE) returned.set(-1)
                if (event == Lifecycle.Event.ON_RESUME) returned.compareAndSet(-1, now())
            }
            try {
                ui.runOnIdle {
                    activity.lifecycle.addObserver(observer)
                    activity.startActivity(send.setClassName("org.synapseworks.pageharbor.m04r8smoke",
                        "org.synapseworks.pageharbor.protectedpdf.M05ShareTargetActivity"))
                }
                ui.waitUntil(20000) { returned.get() > 0 }
                inst.sendStatus(0, Bundle().apply { putLong("scan_ms_receiver_return", returned.get() - start) })
            } finally { ui.runOnIdle { activity.lifecycle.removeObserver(observer) } }
        }
        inst.targetContext.contentResolver.openInputStream(uri)!!.use {
            check(it.readBytes().let { bytes -> bytes.take(5) == "%PDF-".toByteArray().toList() &&
                bytes.takeLast(1024).toByteArray().decodeToString().contains("%%EOF") })
        }
    }
}

/** API 26 and 27 require the host to grant CAMERA on the disposable test install. */
internal fun requireSyntheticCameraPermission(inst: Instrumentation) {
    val app = inst.targetContext
    check(app.packageName.endsWith(".phase2test"))
    if (android.os.Build.VERSION.SDK_INT >= 28) {
        inst.uiAutomation.grantRuntimePermission(app.packageName, Manifest.permission.CAMERA)
    }
    check(app.checkSelfPermission(Manifest.permission.CAMERA) == android.content.pm.PackageManager.PERMISSION_GRANTED) {
        "Grant CAMERA on the isolated phase2Test package before running the synthetic camera tests"
    }
}
