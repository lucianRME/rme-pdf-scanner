package org.synapseworks.pageharbor.viewer

import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.view.Surface
import android.view.SurfaceControl
import android.view.View
import androidx.annotation.RequiresApi

/** An opaque compositor layer that can cover a live task while its UI rendering is paused. */
@RequiresApi(31)
internal class ViewerPrivacyCover(private val decor: View) {
    private val layer = SurfaceControl.Builder()
        .setName("PDF viewer privacy cover")
        .setBufferSize(1, 1)
        .setFormat(PixelFormat.RGBX_8888)
        .build()

    init {
        val surface = Surface(layer)
        try {
            val canvas = surface.lockCanvas(null)
            canvas.drawColor(Color.BLACK)
            surface.unlockCanvasAndPost(canvas)
        } finally {
            surface.release()
        }
    }

    fun cover() {
        val root = decor.rootSurfaceControl ?: return
        val transaction = root.buildReparentTransaction(layer) ?: return
        transaction.use {
            it.setLayer(layer, Int.MAX_VALUE)
                .setGeometry(layer, Rect(0, 0, 1, 1), Rect(0, 0, decor.width, decor.height), Surface.ROTATION_0)
                .setVisibility(layer, true)
                .apply()
        }
    }

    fun uncoverOnDraw() {
        val root = decor.rootSurfaceControl ?: return
        val transaction = SurfaceControl.Transaction().setVisibility(layer, false)
        if (!root.applyTransactionOnDraw(transaction)) transaction.close()
        decor.invalidate()
    }

    fun release() {
        SurfaceControl.Transaction().use { it.reparent(layer, null).apply() }
        layer.release()
    }
}
