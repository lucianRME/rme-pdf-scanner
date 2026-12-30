package org.synapseworks.pageharbor.quality

import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.os.Bundle
import java.io.File
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import org.synapseworks.pageharbor.ocr.MlKitOcrEngine
import org.synapseworks.pageharbor.ocr.OcrPage
import java.io.ByteArrayOutputStream
import java.text.Normalizer
import org.junit.*
import org.synapseworks.pageharbor.businesscard.CardRecognition
import org.synapseworks.pageharbor.image.*
import org.synapseworks.pageharbor.receipt.*

class OpticalRecognitionTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private fun record(name: String, datum: String) = inst.sendStatus(0, Bundle().apply { putString("optics_$name", datum) })
    private fun render(lines: List<String>, size: Float, filter: DocumentFilter, rotate: Boolean = false, font: Typeface = Typeface.SANS_SERIF): ByteArray {
        val w = 1800
        val h = maxOf(500, 140 * lines.size)
        val image = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(image)
            canvas.drawColor(Color.WHITE)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size; color = Color.BLACK; typeface = font }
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

    @Test fun multilingualPrintStudy() {
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("optics") == "yes")
        val lines = listOf("Fresh paper", "Știință și pâine", "Grüße für Öl", "École à Noël", "Città e caffè", "Niño y café")
        val styles = listOf(Typeface.SANS_SERIF, Typeface.create("serif", Typeface.BOLD),
            Typeface.create("sans-serif", Typeface.ITALIC), Typeface.SERIF)
        for ((language, prefix) in lines.withIndex()) for ((index, pt) in listOf(6, 9, 14, 24).withIndex()) {
            val line = "$prefix 23/11/2026 48,40"
            for (filter in listOf(DocumentFilter.ORIGINAL, DocumentFilter.AUTO_ENHANCE, DocumentFilter.DOCUMENT_CLEANUP)) {
                val bytes = render(listOf(line), pt * 200f / 72, filter, font = styles[index])
                val actual = CardRecognition.recognizePrintedPage({ bytes.inputStream() })?.text.orEmpty()
                    .trim().split(Regex("""\s+""")).joinToString(" ")
                val vocabulary = (line + " " + actual).split(' ').distinct()
                fun words(s: String) = s.split(' ').map { vocabulary.indexOf(it) + 65 }
                val accents = prefix.filter { it.code > 127 }
                val kept = accents.toSet().sumOf { c -> minOf(actual.count { it == c }, accents.count { it == c }) }
                record("print_${language}_${pt}_$filter", listOf(errors(line, actual), line.length,
                    errors(words(line).map { it.toChar() }.joinToString(""), words(actual).map { it.toChar() }.joinToString("")),
                    words(line).size, listOf("23/11/2026","48,40").count { it in actual.split(' ') }, kept, accents.length).joinToString(","))
            }
        }
    }

    /** Same glyphs straight to the recognizer and through the app decoder. No OCR text logged. */
    @Test fun isolateRomanianRecognition() {
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("optics") == "yes")
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val engine = MlKitOcrEngine()
        val inputs = listOf("Șase țări și țărani", "Măr și pâine", "Cântă în grădină", "Preț și cantitate", "Market receipt", "ă â î ș ț", "Ă Â Î Ș Ț")
        fun score(truth: String, result: String): String {
            // Diagnostic comparison only. Literal NFC is always the primary score.
            fun base(text: String) = Normalizer.normalize(text, Normalizer.Form.NFD)
                .filterNot { it.category == CharCategory.NON_SPACING_MARK }
            return "${errors(truth, result)},${errors(base(truth), base(result))},${truth.length}"
        }
        try {
            for ((font, face) in listOf(Typeface.SANS_SERIF, Typeface.SERIF).withIndex()) {
                for ((i, truth) in inputs.withIndex()) {
                    val bitmap = Bitmap.createBitmap(1600, 360, Bitmap.Config.ARGB_8888)
                    try {
                        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 100f; typeface = face }
                        check(paint.measureText(truth) < 1500)
                        Canvas(bitmap).apply { drawColor(Color.WHITE); drawText(truth, 50f, 220f, paint) }
                        val direct = Tasks.await(recognizer.process(InputImage.fromBitmap(bitmap, 0))).text
                        record("ro_${font}_${i}_direct", score(truth, direct))
                        for (format in listOf(Bitmap.CompressFormat.PNG, Bitmap.CompressFormat.JPEG)) {
                            val bytes = ByteArrayOutputStream().also { check(bitmap.compress(format, 95, it)) }.toByteArray()
                            val page = engine.recognize(listOf(OcrPage { bytes.inputStream() })).pages.single()
                            Assert.assertNull(page.error)
                            record("ro_${font}_${i}_$format", score(truth, page.text))
                        }
                    } finally { bitmap.recycle() }
                }
            }
        } finally { recognizer.close() }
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

    /** New layouts held out from the text-only label fixtures. Do not infer a total from tender. */
    @Test fun independentPrintedTotals() {
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("optics") == "yes")
        val receipts = listOf(
            listOf("BAY SHOP", "Date 17/09/2026", "Sub-total|16.00", "VAT|3.68", "TOTAL INC VAT|19.68", "Visa Debit|19.68") to "19.68",
            listOf("TEST STORE", "TAX|1.23", "Total EUR|8.75", "Amount payable|9.00") to null,
            listOf("PIATA TEST", "TOTAL FARA TVA|32,00", "TVA 19%|6,08", "TOTAL CU TVA|38,08", "CARD BANCAR|38,08") to "38.08",
            listOf("BON FISCAL", "TOTAL LEI|8,00", "SUMA DE PLATA|6,00", "REST|2,00") to null,
            listOf("BAY TRAM", "Contactless|18.99", "VAT 23%|3.55", "CHANGE|0.00") to null,
            listOf("LAC TEST", "DATA 24.08.2026", "SUMA DE PLATA|75,20", "NUMERAR|80,00", "REST DE DAT|4,80") to "75.20",
        )
        var mistakes = 0
        receipts.forEachIndexed { index, (lines, expected) ->
            val bytes = render(lines, 60f, DocumentFilter.ORIGINAL)
            val page = requireNotNull(CardRecognition.recognizePrintedPage({ bytes.inputStream() }))
            val parsed = requireNotNull(ReceiptParser.parse(page.text, page.layout))
            val total = parsed.draft().normalized(ReceiptRules())?.get(ReceiptField.TOTAL)
            val status = when {
                total == expected -> if (total == null) "withheld" else "correct"
                total == null -> "missing"
                else -> "incorrect"
            }
            record("total_$index", status)
            if (total != expected) mistakes++
        }
        Assert.assertEquals(0, mistakes)
    }

    /** Same synthetic page through both offline recognizers, before and after a PDF round trip. */
    @Test fun payableAcrossRecognitionPaths() {
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("optics") == "yes")
        val cases = listOf(
            listOf("MARKET", "VAT 1.15", "T O T A L 6.15", "Cash 10.00") to "6.15",
            listOf("FARMACIE", "TOTAL TVA 1,70", "T0TAL DE PLATA 20,60 LEI") to "20.60",
            listOf("INVOICE", "Previous balance 71.00", "BALANCE DUE 52.15") to "52.15",
            listOf("MAGAZIN", "Subtotal 12,00", "Total TVA 2,28", "CARD 14,28") to null,
            listOf("DINER", "AMOUNT DUE 31.70", "GRAND TOTAL 33.70") to null,
            listOf("BENZINA", "TOTAL DE PLATA 251,90", "REST 8,10") to "251.90",
        )
        val engine = MlKitOcrEngine()
        var unsafe = 0
        cases.forEachIndexed { index, (lines, expected) ->
            val jpeg = render(lines, 64f, DocumentFilter.ORIGINAL)
            for ((kind, bytes) in listOf("jpeg" to jpeg, "pdf" to roundTrip(jpeg))) {
                val receipt = requireNotNull(CardRecognition.recognizePrintedPage({ bytes.inputStream() }))
                val document = engine.recognize(listOf(OcrPage { bytes.inputStream() })).pages.single()
                Assert.assertNull(document.error)
                for ((path, page) in listOf("receipt" to receipt, "document" to document)) {
                    if (index == 0) {
                        val fused = page.layout?.lines?.any { line ->
                            line.elements.singleOrNull()?.text?.matches(Regex("""(?i)TOTAL[0-9]+[.,][0-9]{2}""")) == true
                        }
                        record("fused_${kind}_$path", fused.toString())
                    }
                    for (positioned in listOf(false, true)) {
                        val layout = if (positioned) requireNotNull(page.layout) else null
                        val result = requireNotNull(ReceiptParser.parse(page.text, layout))
                        val total = result.draft().normalized(ReceiptRules())?.get(ReceiptField.TOTAL)
                        val status = when {
                            total == null -> if (expected == null) "withheld" else "missing"
                            total == expected -> "correct"
                            else -> "incorrect"
                        }
                        if (status == "incorrect") unsafe++
                        record("payable_${index}_${kind}_${path}_$positioned", status)
                    }
                }
            }
        }
        Assert.assertEquals(0, unsafe)
    }

    @Test fun paymentSummaryControls() {
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("optics") == "yes")
        val cases = listOf(
            listOf("GROCERY", "VAT 2.37", "TOTAL18.72", "Cash 20.00") to "18.72",
            listOf("MAGAZIN", "TVA 3,04", "T O TAL 19,04", "Numerar 20,00") to "19.04",
            listOf("CAFE", "Tax 0.60", "TOTAL4.60", "Card 4.60") to "4.60",
            listOf("STATION", "VAT 1.07", "TOTALVAT5.72", "Cash 10.00") to null,
            listOf("PHARMACY", "VAT 1.23", "TOTAL6.40", "Cash 10.00", "Amount due 7.30") to null,
            listOf("MARKET", "VAT 1.14", "TOTAL7.6", "Cash 10.00") to null,
        )
        for ((i, example) in cases.withIndex()) {
            val (lines, expected) = example
            val bytes = render(lines, if (i % 2 == 0) 58f else 76f, DocumentFilter.ORIGINAL,
                font = if (i % 3 == 0) Typeface.SERIF else Typeface.SANS_SERIF)
            val page = requireNotNull(CardRecognition.recognizePrintedPage({ bytes.inputStream() }))
            val result = requireNotNull(ReceiptParser.parse(page.text, page.layout))
            val total = result.draft().normalized(ReceiptRules())?.get(ReceiptField.TOTAL)
            record("control_$i", when {
                total == null -> if (expected == null) "withheld" else "missing"
                total == expected -> "correct"
                else -> "incorrect"
            })
            Assert.assertTrue("Unsafe optical control $i", total == null || total == expected)
        }
    }

    private fun roundTrip(bytes: ByteArray): ByteArray {
        val file = File.createTempFile("synthetic", ".pdf", inst.targetContext.cacheDir)
        val image = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inMutable = true })
        try {
            val pdf = PdfDocument()
            try {
                val info = PdfDocument.PageInfo.Builder(image.width, image.height, 1).create()
                val page = pdf.startPage(info)
                try { page.canvas.drawBitmap(image, null, Rect(0, 0, image.width, image.height), null) }
                finally { pdf.finishPage(page) }
                file.outputStream().use { pdf.writeTo(it) }
            } finally { pdf.close() }
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
                PdfRenderer(descriptor).use { renderer ->
                    renderer.openPage(0).use { page ->
                        image.eraseColor(Color.WHITE)
                        page.render(image, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    }
                }
            }
            return ByteArrayOutputStream().also { check(image.compress(Bitmap.CompressFormat.PNG, 100, it)) }.toByteArray()
        } finally {
            image.recycle()
            file.delete()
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
