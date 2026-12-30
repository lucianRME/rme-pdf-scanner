package org.synapseworks.pageharbor.ui.home

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.synapseworks.pageharbor.document.booklayout.BookPreviewImage
import org.synapseworks.pageharbor.document.crop.PageCrop
import org.synapseworks.pageharbor.document.crop.rectifyCrop
import org.synapseworks.pageharbor.document.session.DocumentImageMetadata
import org.synapseworks.pageharbor.image.DocumentFilter
import org.synapseworks.pageharbor.image.ManualImageAdjustments
import org.synapseworks.pageharbor.ui.theme.PageHarborTheme

class CropWorkspaceTest {
    @get:Rule val ui = createComposeRule()

    @Test fun normalizedSidePositionsMatchRenderedAndRectifiedPageAcrossShapes() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val folder = File(app.cacheDir, "test-edges-" + java.util.UUID.randomUUID())
        check(folder.mkdirs())
        var photo by mutableStateOf<BookPreviewImage?>(null)
        val crop = PageCrop.FULL.moveHandle(5, -.25f, 0f).moveHandle(7, .25f, 0f)
        ui.setContent {
            PageHarborTheme {
                Box(Modifier.size(264.dp, 320.dp).testTag("fixture"), contentAlignment = Alignment.Center) {
                    photo?.let {
                        CropImage(it, 1, DocumentFilter.ORIGINAL, ManualImageAdjustments(), crop,
                            onMove = { _, _, _ -> }, maxImageHeight = 320.dp)
                    }
                }
            }
        }
        try {
            for ((width, height) in listOf(320 to 480, 480 to 320, 120 to 1080, 1080 to 120, 64 to 64)) {
                val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                val file = File(folder, "$width.png")
                try {
                    bitmap.eraseColor(Color.BLUE)
                    Canvas(bitmap).drawRect(width * .25f, 0f, width * .75f, height.toFloat(),
                        Paint().apply { color = Color.RED })
                    file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                    val result = rectifyCrop(bitmap, crop)
                    try {
                        assertEquals(width / 2, result.width)
                        assertEquals(height, result.height)
                        for (x in listOf(2, result.width - 3)) {
                            assertEquals(Color.RED, result.getPixel(x, height / 2))
                        }
                    } finally { result.recycle() }
                } finally { bitmap.recycle() }

                ui.runOnIdle { photo = BookPreviewImage(file, DocumentImageMetadata(file.length(), width, height)) }
                val workspace = ui.onNodeWithTag("fixture")
                val bounds = workspace.fetchSemanticsNode().boundsInRoot
                val side = ui.onNodeWithTag("import-crop-edge-3").assertIsDisplayed()
                val x = (side.fetchSemanticsNode().boundsInRoot.center.x - bounds.left).toInt()
                val y = (bounds.height * .5f).toInt()
                // For narrow receipts, the left and right focus boxes overlap. Sample
                // inside the visible page between the grips, away from the border.
                ui.waitUntil(10_000) {
                    val screen = workspace.captureToImage().asAndroidBitmap()
                    Color.red(screen.getPixel(screen.width / 2, y)) > 225 &&
                        Color.blue(screen.getPixel(screen.width / 2, y)) < 45
                }
                if (width >= height / 2 && height >= width / 2) {
                    val screen = workspace.captureToImage().asAndroidBitmap()
                    val row = (screen.height * .36f).toInt()
                    val offset = (bounds.width * .03f).toInt()
                    assertEquals(Color.BLUE, screen.getPixel(x - offset, row))
                    assertEquals(Color.RED, screen.getPixel(x + offset, row))
                }
                ui.runOnIdle { photo = null }
                ui.waitForIdle()
            }
        } finally { folder.deleteRecursively() }
    }
}
