package org.synapseworks.pageharbor.document

import android.content.Context
import org.synapseworks.pageharbor.privacy.R

enum class PdfQuality(val label: Int, internal val longestEdge: Int, internal val jpegQuality: Int) {
    ORIGINAL(R.string.pdf_quality_original, 0, 100),
    BALANCED(R.string.pdf_quality_balanced, 2600, 88),
    SMALL(R.string.pdf_quality_small, 1900, 78),
    VERY_SMALL(R.string.pdf_quality_very_small, 1400, 66);

    companion object {
        fun read(context: Context): PdfQuality {
            val value = context.getSharedPreferences("pdf_output", Context.MODE_PRIVATE).getString("quality", null)
            return entries.firstOrNull { it.name == value } ?: ORIGINAL
        }
    }

    fun persist(context: Context) {
        context.getSharedPreferences("pdf_output", Context.MODE_PRIVATE).edit().putString("quality", name).apply()
    }
}
