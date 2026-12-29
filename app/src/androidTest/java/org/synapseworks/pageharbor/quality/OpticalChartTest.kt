package org.synapseworks.pageharbor.quality

import android.graphics.*
import android.os.Bundle
import androidx.test.platform.app.InstrumentationRegistry
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.*
import org.junit.*
import org.synapseworks.pageharbor.image.*
import org.synapseworks.pageharbor.ocr.MlKitOcrEngine
import org.synapseworks.pageharbor.ocr.OcrPage

/** The chart, measurements and OCR inputs are generated locally. No camera or document access. */
class OpticalChartTest {
    private val width = 1560
    private val height = 1000
    private val patches = intArrayOf(0xffaa482e.toInt(),0xff387948.toInt(),0xff3262af.toInt(),0xffad9867.toInt())
    private val sizes = listOf(16f,22f,32f,48f,72f)

    private fun chart(): IntArray {
        val image = Bitmap.createBitmap(width,height,Bitmap.Config.ARGB_8888)
        return try {
            val canvas = Canvas(image)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            val random = java.util.Random(117)
            val pixels = IntArray(width * height) { i ->
                val x = i % width
                val y = i / width
                val shadow = (1 - abs(x - 420) / 420f).coerceIn(0f,1f)
                val value = when {
                    y > 880 -> 230 + random.nextInt(13) - 6
                    y > 805 -> 248 + (x * 7 / width)
                    else -> 234 - (79*shadow).roundToInt()
                }
                Color.rgb(value,value,value)
            }
            image.setPixels(pixels,0,width,0,0,width,height)
            paint.color = Color.rgb(38,38,38)
            sizes.forEachIndexed { n, size ->
                paint.textSize = size
                canvas.drawText("Harbor marker 80635",90f,145f+n*105f,paint)
            }
            for (x in 860..1359 step 4) canvas.drawRect(x.toFloat(),140f,x+2f,232f,paint)
            canvas.drawRect(1150f,300f,1360f,390f,paint)
            paint.color = Color.rgb(213,213,213)
            canvas.drawRect(960f,460f,1360f,510f,paint)
            patches.forEachIndexed { n, c ->
                paint.color = c
                canvas.drawRect(850f+130*n,600f,950f+130*n,750f,paint)
            }
            image.getPixels(pixels,0,width,0,0,width,height)
            pixels
        } finally { image.recycle() }
    }

    private fun jpeg(pixels: IntArray, quality: Int): ByteArray {
        val image = Bitmap.createBitmap(pixels,width,height,Bitmap.Config.ARGB_8888)
        return try {
            ByteArrayOutputStream().also { check(image.compress(Bitmap.CompressFormat.JPEG,quality,it)) }.toByteArray()
        } finally { image.recycle() }
    }

    private fun pixels(bytes: ByteArray): IntArray {
        val image = BitmapFactory.decodeByteArray(bytes,0,bytes.size)
        return try {
            IntArray(width*height).also { image.getPixels(it,0,width,0,0,width,height) }
        } finally { image.recycle() }
    }

    private fun metrics(p: IntArray, ref: IntArray): String {
        fun gray(x: Int,y: Int) = Color.green(p[y*width+x])
        fun flat(x: Int,y: Int) = (0 until 40).map { gray(x+it,y) }.average()
        val bars = (860..1359 step 4).map { gray(it+2,170)-gray(it,170) }.average()
        val colourError = patches.mapIndexed { n, c ->
            val px=p[650*width+890+130*n]
            listOf(0,8,16).map { abs(((c ushr it) and 255)-((px ushr it) and 255)) }.average()
        }.average()
        val noise = (50..1510).map { gray(it,933).toDouble() }
        val mean = noise.average()
        val sigma = sqrt(noise.map { (it-mean).pow(2) }.average())
        val loss = p.indices.sumOf { (Color.green(p[it])-Color.green(ref[it])).toDouble().pow(2) } / p.size
        val neutral = p[66*width+1000]
        val edgeOvershoot = (1144..1149).maxOf { gray(it,339) } - flat(1080,339)
        val clipped = (50..1510).count { gray(it,845)==255 }
        return listOf(flat(1000,60), flat(400,60), bars, flat(1000,420)-flat(1000,490),colourError,
            abs(Color.red(neutral)-Color.blue(neutral)), sigma, edgeOvershoot, clipped, sqrt(loss))
            .joinToString(",") { "%.2f".format(java.util.Locale.ROOT,it.toDouble()) }
    }

    @Test fun chartThroughExistingFiltersAndJpeg() {
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("optics")=="yes")
        val inst = InstrumentationRegistry.getInstrumentation()
        val app = inst.targetContext
        check(app.packageName.endsWith(".phase2test"))
        val reference = chart()
        val bytes = jpeg(reference,95)
        val input = pixels(bytes)
        val pristine = input.copyOf()
        for (f in listOf(DocumentFilter.ORIGINAL,DocumentFilter.DOCUMENT_CLEANUP,
            DocumentFilter.SHADOW_GLARE_BALANCED_V1,DocumentFilter.PAPER_WHITE_COLOUR_BALANCED_V1,
            DocumentFilter.AUTO_ENHANCE)) {
            val out=DocumentImageFilterEngine.apply(ArgbImage(width,height,input),f).pixels
            Assert.assertArrayEquals(pristine,input)
            val encoded=if(f==DocumentFilter.ORIGINAL) bytes else jpeg(out,100)
            val page=MlKitOcrEngine().recognize(listOf(OcrPage { encoded.inputStream() })).pages.single()
            Assert.assertNull(page.error)
            val count=page.text.lines().count { it.trim()=="Harbor marker 80635" }
            File(app.cacheDir,"optical-$f.jpg").writeBytes(encoded)
            inst.sendStatus(0,Bundle().apply {
                putString("chart_$f",metrics(pixels(encoded),reference)+",$count,${encoded.size}")
            })
        }
        val copied = jpeg(input,95)
        inst.sendStatus(0,Bundle().apply {
            putString("chart_extra_jpeg",metrics(pixels(copied),reference)+",-,${copied.size}")
        })
    }
}
