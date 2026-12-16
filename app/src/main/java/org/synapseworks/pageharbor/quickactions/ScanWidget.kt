package org.synapseworks.pageharbor.quickactions

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.widget.RemoteViews
import org.synapseworks.pageharbor.R

/** Stateless launcher controls. No document access, stored widget IDs, polling or pin requests. */
class ScanWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { id -> render(context, manager, id, manager.getAppWidgetOptions(id)) }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context, manager: AppWidgetManager, id: Int, options: Bundle,
    ) = render(context, manager, id, options)

    private fun render(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        fun views(layout: Int) = RemoteViews(context.packageName, layout).apply {
            fun bind(view: Int, scan: QuickScan) {
                val launch = PendingIntent.getActivity(context, 0, scan.entryIntent(context), PendingIntent.FLAG_IMMUTABLE)
                setOnClickPendingIntent(view, launch)
            }
            bind(R.id.widget_document, QuickScan.DOCUMENT)
            if (layout != R.layout.scan_compact) {
                bind(R.id.widget_receipt, QuickScan.RECEIPT)
                bind(R.id.widget_card, QuickScan.CARD)
            }
        }
        val compact = views(R.layout.scan_compact)
        val wide = views(R.layout.scan_wide)
        val labelled = views(R.layout.scan_labels)
        val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            RemoteViews(mapOf(
                SizeF(40f, 40f) to compact,
                SizeF(152f, 48f) to wide,
                SizeF(264f, 88f) to labelled,
            ))
        } else {
            fun layout(width: Int, height: Int) = when {
                width >= 264 && height >= 88 -> labelled
                width >= 152 && height >= 48 -> wide
                else -> compact
            }
            RemoteViews(
                layout(options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH),
                    options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)),
                layout(options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH),
                    options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)),
            )
        }
        manager.updateAppWidget(id, result)
    }
}
