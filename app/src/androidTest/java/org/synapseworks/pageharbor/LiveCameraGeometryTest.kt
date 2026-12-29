package org.synapseworks.pageharbor

import android.Manifest
import androidx.camera.view.PreviewView
import androidx.core.view.descendants
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class LiveCameraGeometryTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun openStreamingDocument(): PreviewView {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val pkg = instrumentation.targetContext.packageName
        check(pkg.endsWith(".phase2test"))
        instrumentation.uiAutomation.grantRuntimePermission(pkg, Manifest.permission.CAMERA)
        compose.runOnIdle { compose.activity.openContinuousCapture(singlePage = true) }
        compose.waitUntil(20_000) {
            compose.onAllNodesWithTag("capture-viewfinder").fetchSemanticsNodes().size == 1
        }
        val view = compose.runOnIdle {
            (compose.activity.window.decorView as android.view.ViewGroup).descendants
                .filterIsInstance<PreviewView>().single()
        }
        compose.waitUntil(20_000) {
            view.previewStreamState.value == PreviewView.StreamState.STREAMING
        }
        return view
    }

    @Test fun halfTurnRotatesTheStreamingSensorTransformWithoutRecreation() {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val view = openStreamingDocument()
        val initial = compose.runOnIdle { view.display.rotation }
        fun axis() = compose.runOnIdle {
            val vector = floatArrayOf(1f, 0f)
            requireNotNull(view.sensorToViewTransform).mapVectors(vector)
            vector
        }
        val before = axis()
        try {
            val opposite = (initial + 2) % 4
            assertTrue(automation.setRotation(opposite))
            compose.waitUntil(10_000) { view.display?.rotation == opposite }
            compose.waitUntil(10_000) {
                if (view.previewStreamState.value != PreviewView.StreamState.STREAMING) return@waitUntil false
                val after = axis()
                before[0] * after[0] + before[1] * after[1] < 0f
            }
        } finally {
            automation.setRotation(android.app.UiAutomation.ROTATION_UNFREEZE)
        }
    }

    @Test fun documentPreviewNeverHidesCapturedEdgesBehindControlsOrOutsideTheView() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val view = openStreamingDocument()
        val image = compose.onNodeWithTag("capture-viewfinder").fetchSemanticsNode().boundsInRoot
        val shutter = compose.onNodeWithTag("capture-shutter").fetchSemanticsNode().boundsInRoot
        val scale = compose.runOnIdle {
            assertEquals(androidx.camera.core.ViewPort.FIT, requireNotNull(view.viewPort).scaleType)
            view.scaleType
        }
        instrumentation.sendStatus(0, android.os.Bundle().apply {
            putString("stream", "Streaming preview $image, shutter $shutter, scale $scale\n")
        })
        assertTrue("Preview $image, shutter $shutter, scale $scale",
            !image.overlaps(shutter) && scale == PreviewView.ScaleType.FIT_CENTER)
    }

    @Test fun localScannersShareThePhysicalThumbPositionAndRespectTheirFramingMode() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val pkg = instrumentation.targetContext.packageName
        check(pkg.endsWith(".phase2test"))
        instrumentation.uiAutomation.grantRuntimePermission(pkg, Manifest.permission.CAMERA)
        val activity = compose.activity
        fun geometry(imageTag: String, actionTag: String) {
            compose.waitUntil(20_000) { compose.onAllNodesWithTag(imageTag).fetchSemanticsNodes().size == 1 }
            val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
            val image = compose.onNodeWithTag(imageTag).fetchSemanticsNode().boundsInRoot
            val action = compose.onNodeWithTag(actionTag).assertIsDisplayed().assertHasClickAction().fetchSemanticsNode().boundsInRoot
            if (imageTag == "capture-viewfinder") {
                assertTrue(imageTag, image.width > 0 && image.height > 0 && !image.overlaps(action))
                assertEquals(image, root.intersect(image))
            } else {
                assertEquals(imageTag, root.width, image.width, 2f)
                assertEquals(imageTag, root.height, image.height, 2f)
            }
            assertTrue(actionTag, action.center.x > root.right - root.width * .25f)
            assertTrue(actionTag, action.center.y > root.bottom - root.height * .25f)
        }
        fun back() = compose.runOnIdle { activity.onBackPressedDispatcher.onBackPressed() }

        compose.runOnIdle { activity.openContinuousCapture(singlePage = true) }
        for (mode in listOf("document", "batch", "book")) {
            compose.onNodeWithTag("capture-mode-" + mode).performScrollTo().performClick()
            geometry("capture-viewfinder", "capture-shutter")
        }
        compose.onNodeWithTag("capture-open-card-copy").performScrollTo().performClick()
        geometry("id-viewfinder", "id-shutter")
        compose.onAllNodesWithTag("id-shutter").assertCountEquals(1)
        back()

        compose.runOnIdle { activity.openBusinessCard() }
        geometry("card-viewfinder", "card-shutter")
        back()
        compose.runOnIdle { activity.openReceipt() }
        geometry("receipt-viewfinder", "receipt-shutter")
        back()
        compose.runOnIdle { activity.openTable() }
        geometry("table-viewfinder", "table-shutter")
        back()
        compose.runOnIdle { activity.openQrScanner() }
        geometry("qr-viewfinder", "qr-pause")
        compose.onNodeWithTag("qr-pause").performClick()
        compose.onNodeWithTag("qr-resume").assertIsDisplayed().performClick()
        geometry("qr-viewfinder", "qr-pause")
        back()
    }
}

