package org.synapseworks.pageharbor.quality

import android.graphics.*
import android.os.Bundle
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import java.io.ByteArrayOutputStream
import java.text.Normalizer
import org.junit.*
import org.synapseworks.pageharbor.businesscard.CardRecognition
import org.synapseworks.pageharbor.image.*
import org.synapseworks.pageharbor.receipt.*

class OpticalRecognitionTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private fun record(name: String, datum: String) = inst.sendStatus(0, Bundle().apply { putString("optics_$name", datum) })
    private fun render(lines: List<String>, size: Float, filter: DocumentFilter, rotate: Boolean = false): ByteArray {
        val w = 1800
        val h = maxOf(500, 140 * lines.size)
        val image = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(image)
            canvas.drawColor(Color.WHITE)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size; color = Color.BLACK; typeface = Typeface.SANS_SERIF }
            lines.forEachIndexed { i, text ->
                val y = if (lines.size == 1) 290f else 105f + i * 140f
                canvas.drawText(text.substringBefore('|'),80f,y,paint)
                if ('|' in text) canvas.drawText(text.substringAfter('|'),1250f,y,paint)
            }
            if (filter != DocumentFilter.ORIGINAL) {
                val pixels = IntArray(w*h)
                image.getPixels(pixels,0,w,0,0,w,h)
                image.setPixels(DocumentImageFilterEngine.apply(ArgbImage(w,h,pixels),filter).pixels,0,w,0,0,w,h)
            }
            val result = if (rotate) Bitmap.createBitmap(image,0,0,w,h,Matrix().apply { setRotate(-90f) },true) else image
            return try { ByteArrayOutputStream().also { check(result.compress(Bitmap.CompressFormat.JPEG,100,it)) }.toByteArray() }
            finally { if (image !== result) result.recycle() }
        } finally { image.recycle() }
    }

    private fun errors(expected: String, raw: String): Int {
        val actual = Normalizer.normalize(raw.trim(),Normalizer.Form.NFC)
        var row = IntArray(expected.length+1) { it }
        actual.forEachIndexed { i, c ->
            val next = IntArray(row.size)
            next[0] = i+1
            expected.forEachIndexed { j, e ->
                next[j+1] = minOf(next[j]+1, row[j+1]+1, row[j]+if (c==e) 0 else 1)
            }
            row = next
        }
        return row.last()
    }

    @Test fun compareInputs() {
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("optics") == "yes")
        for ((i, line) in listOf("Șase țări și țărani","Măr și pâine","First marker","Second page").withIndex()) {
            for ((size, filter) in listOf(112f to DocumentFilter.ORIGINAL, 48f to DocumentFilter.ORIGINAL,
                76f to DocumentFilter.ORIGINAL, 112f to DocumentFilter.DOCUMENT_CLEANUP,
                112f to DocumentFilter.HIGH_CONTRAST, 112f to DocumentFilter.AUTO_ENHANCE, 112f to DocumentFilter.GRAYSCALE)) {
                val bytes = render(listOf(line),size,filter)
                val page = requireNotNull(CardRecognition.recognizePrintedPage({ bytes.inputStream() }))
                record("line_${i}_${size}_$filter", "${errors(line,page.text)}/${line.length}")
            }
            val bytes = render(listOf(line),112f,DocumentFilter.ORIGINAL,true)
            val page = requireNotNull(CardRecognition.recognizePrintedPage({ bytes.inputStream() },90))
            record("line_${i}_rotated", "${errors(line,page.text)}/${line.length}")
        }
    }

    @Test fun printedFields() {
        val rows = listOf(
            listOf("TEST MARKET","Date: 24/12/2026","Subtotal|20.00","VAT|3.80","TOTAL EUR|21.80","Cash tendered|25.00","Change due|3.20","Discount|-2.00","Refund|-1.00"),
            listOf("TEST MARKET","DATA: 24.12.2026","SUBTOTAL|20,00","TOTAL TVA|3,80","TOTAL LEI|21,80","NUMERAR|25,00","REST|3,20","REDUCERE|-2,00","RETUR|-1,00"),
        )
        var misses = 0
        rows.forEachIndexed { i, lines ->
            val expected = listOf("TEST MARKET","2026-12-24",if(i==0) "EUR" else "RON","20.00","3.80","21.80","25.00","3.20","-2.00","-1.00")
            val bytes = render(lines,64f,DocumentFilter.ORIGINAL)
            val times = mutableListOf<Long>()
            val count = if (InstrumentationRegistry.getArguments().getString("optics")=="yes") 6 else 1
            repeat(count) { trial ->
                val start = SystemClock.elapsedRealtime()
                val page = requireNotNull(CardRecognition.recognizePrintedPage({ bytes.inputStream() }))
                val parsed = requireNotNull(ReceiptParser.parse(page.text,page.layout))
                times += SystemClock.elapsedRealtime()-start
                val fields = parsed.draft().normalized(ReceiptRules()).orEmpty()
                val wrong = ReceiptField.entries.filter { fields[it] != expected[it.ordinal] }
                if (trial == 0) {
                    record("fields_$i",wrong.joinToString { it.name }.ifEmpty { "all" })
                    record("row_errors_$i",lines.mapIndexed { n, line ->
                        errors(line.replace("|"," "),parsed.rows.getOrNull(n)?.text.orEmpty())
                    }.joinToString())
                }
                misses += wrong.size
            }
            record("times_$i", times.joinToString())
        }
        Assert.assertEquals(0,misses)
    }
}
