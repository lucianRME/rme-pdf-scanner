package org.synapseworks.pageharbor.quality

import android.Manifest
import android.hardware.camera2.*
import android.os.Bundle
import android.os.SystemClock
import android.widget.FrameLayout
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.content.ContextCompat
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.*
import org.junit.*
import org.synapseworks.pageharbor.MainActivity
import org.synapseworks.pageharbor.document.capture.ContinuousCameraConfiguration

/** Independent CameraX acquisition measurement. Only bind on an explicit synthetic-camera run. */
@androidx.annotation.OptIn(ExperimentalCamera2Interop::class)
class CameraStageTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    @Test fun cameraStages() {
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("syntheticCamera")=="yes")
        val inst = InstrumentationRegistry.getInstrumentation()
        val app = inst.targetContext
        check(app.packageName.endsWith(".phase2test"))
        inst.uiAutomation.grantRuntimePermission(app.packageName,Manifest.permission.CAMERA)
        fun now() = SystemClock.elapsedRealtime()
        val init = now()
        val provider = ProcessCameraProvider.getInstance(app).get(25,TimeUnit.SECONDS)
        val initialized = now()
        val view = ui.runOnIdle {
            PreviewView(ui.activity).apply {
                implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                scaleType = PreviewView.ScaleType.FIT_CENTER
                ui.activity.addContentView(this,FrameLayout.LayoutParams(-1,-1))
            }
        }
        ui.waitUntil(10000) { view.isLaidOut }
        val af = AtomicLong()
        val ae = AtomicLong()
        val callback = object : CameraCaptureSession.CaptureCallback() {
            override fun onCaptureCompleted(session: CameraCaptureSession, request: CaptureRequest, result: TotalCaptureResult) {
                val focus = result.get(CaptureResult.CONTROL_AF_STATE)
                if (focus == CaptureResult.CONTROL_AF_STATE_PASSIVE_FOCUSED ||
                    focus == CaptureResult.CONTROL_AF_STATE_FOCUSED_LOCKED) af.compareAndSet(0,now())
                if (result.get(CaptureResult.CONTROL_AE_STATE) == CaptureResult.CONTROL_AE_STATE_CONVERGED)
                    ae.compareAndSet(0,now())
            }
        }
        val bind = now()
        val (preview,capture) = ui.runOnIdle {
            val rotation = view.display.rotation
            val builder = Preview.Builder().setTargetRotation(rotation)
            Camera2Interop.Extender(builder).setSessionCaptureCallback(callback)
            val preview = builder.build().apply { setSurfaceProvider(view.surfaceProvider) }
            val capture = ContinuousCameraConfiguration.singlePageCapture(rotation)
            provider.bindToLifecycle(ui.activity,CameraSelector.DEFAULT_BACK_CAMERA,UseCaseGroup.Builder()
                .setViewPort(requireNotNull(view.getViewPort(rotation))).addUseCase(preview).addUseCase(capture).build())
            preview to capture
        }
        try {
            ui.waitUntil(20000) { view.previewStreamState.value == PreviewView.StreamState.STREAMING }
            val stream = now()
            repeat(5) { n ->
                val file = File.createTempFile("chart", ".jpg", app.cacheDir)
                try {
                    val done = CompletableDeferred<Long>()
                    val shutter = now()
                    val invoked = AtomicLong()
                    val started = AtomicLong()
                    ui.runOnIdle {
                        invoked.set(now())
                        capture.takePicture(ImageCapture.OutputFileOptions.Builder(file).build(),
                            ContextCompat.getMainExecutor(app), object : ImageCapture.OnImageSavedCallback {
                                override fun onCaptureStarted() { started.set(now()) }
                                override fun onImageSaved(output: ImageCapture.OutputFileResults) { done.complete(now()) }
                                override fun onError(error: ImageCaptureException) { done.completeExceptionally(error) }
                            })
                    }
                    val acquired = runBlocking { withTimeout(30000) { done.await() } }
                    check(file.length() > 0)
                    inst.sendStatus(0,Bundle().apply {
                        putLong("scan_ms_jpeg_$n", acquired-shutter)
                        putLong("dispatch_ms_$n", invoked.get()-shutter)
                        putLong("request_save_ms_$n", acquired-invoked.get())
                        if (started.get() > 0) {
                            putLong("request_start_ms_$n", started.get()-invoked.get())
                            putLong("start_save_ms_$n", acquired-started.get())
                        }
                    })
                } finally { file.delete() }
            }
            inst.sendStatus(0,Bundle().apply {
                putLong("scan_ms_provider",initialized-init)
                putLong("scan_ms_bind_stream",stream-bind)
                if (af.get()!=0L) putLong("scan_ms_focus",af.get()-bind)
                if (ae.get()!=0L) putLong("scan_ms_exposure",ae.get()-bind)
            })
        } finally {
            ui.runOnIdle {
                provider.unbind(preview,capture)
                (view.parent as android.view.ViewGroup).removeView(view)
            }
        }
    }
}
