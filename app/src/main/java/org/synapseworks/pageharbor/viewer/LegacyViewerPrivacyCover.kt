package org.synapseworks.pageharbor.viewer

import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.ViewGroup
import androidx.core.view.doOnPreDraw

/** Covers the live legacy Overview animation even when the activity's last UI buffer is frozen. */
internal class LegacyViewerPrivacyCover(activity: PdfViewerActivity) : SurfaceHolder.Callback {
    private val window = activity.window
    private val view = SurfaceView(activity)
    private var covered = false
    private var generation = 0L

    init {
        view.setZOrderOnTop(true)
        view.setSecure(true)
        view.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        view.isFocusable = false
        view.holder.setFormat(PixelFormat.TRANSLUCENT)
        view.holder.setFixedSize(1, 1)
        view.holder.addCallback(this)
        activity.addContentView(view, ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
        ))
    }

    fun cover() {
        generation++
        covered = true
        paint()
        // Overview may detach the child surface while continuing to animate the old window buffer.
        window.attributes = window.attributes.apply { alpha = 0f }
    }

    fun uncoverOnDraw() {
        if (!covered) return
        val expected = generation
        view.rootView.doOnPreDraw {
            view.postOnAnimation {
                if (expected == generation && view.hasWindowFocus()) {
                    covered = false
                    paint()
                    window.attributes = window.attributes.apply { alpha = 1f }
                }
            }
        }
        view.rootView.invalidate()
    }

    private fun paint() {
        if (!view.holder.surface.isValid) return
        val canvas = view.holder.lockCanvas() ?: return
        try {
            canvas.drawColor(if (covered) Color.BLACK else Color.TRANSPARENT, PorterDuff.Mode.SRC)
        } finally {
            view.holder.unlockCanvasAndPost(canvas)
        }
    }

    override fun surfaceCreated(holder: SurfaceHolder) = paint()
    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = paint()
    override fun surfaceDestroyed(holder: SurfaceHolder) = Unit
}
