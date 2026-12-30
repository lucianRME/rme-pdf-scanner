package org.synapseworks.pageharbor.document.crop

import java.awt.Color
import java.awt.Font
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.math.*
import kotlin.random.Random
import org.synapseworks.pageharbor.image.*

/** Host only. Page coordinates and content masks are generated independently of the detector. */
private const val width = 321
private const val height = 431
private val pages = listOf("A4","Letter","till","ID","card","book","columns","dense","table","ink",
    "photo","colour","stamp","faint","dark","wrinkle","curve","white")
private val negatives = listOf("clipped","empty","texture","box","frame","ambiguous")

private fun sheet(kind: String, sample: Int, w: Int, h: Int): BufferedImage {
    val page = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
    val g = page.createGraphics()
    g.color = when (kind) {
        "dark" -> Color(45,45,46)
        "colour" -> Color(233,224,190)
        else -> Color(240,240,240)
    }
    g.fillRect(0,0,w,h)
    g.color = if (kind == "dark") Color.WHITE else Color(42,43,44)
    g.font = Font(Font.SERIF, Font.PLAIN, if (kind == "dense") 7 else 10)
    if (kind in negatives && kind != "clipped") {
        if (kind == "frame") g.fillRect(5,5,w-10,h-10)
    } else {
        for (y in 20 until h-8 step if (kind == "dense") 9 else 16) {
            g.drawString("Test $sample",9,y)
            if (w>140) g.drawString("EUR 23.65", w/2+6, y)
            if (kind == "table") g.drawLine(8,y+2,w-8,y+2)
        }
        if (kind == "book") g.fillRect(w/2-2,0,4,h)
        if (kind == "stamp") { g.color = Color(170,30,70); g.drawOval(8,h/3,w-16,h/4) }
        if (kind == "photo" || kind == "ID") {
            for (y in 10..h/2) for (x in 9..w/3) page.setRGB(x,y, Color(x%256,y%256,(x+y)%256).rgb)
        }
        if (kind == "ink") {
            g.color = Color(191,194,225)
            for (x in 9 until w-9) g.drawLine(x,h/2,x,h/2+(9*sin(x*.21)).toInt())
        }
        g.color = Color(24,128,172)
        for (x in listOf(6,w-10)) for (y in listOf(6,h-10)) g.fillRect(x,y,4,4)
    }
    g.dispose()
    return page
}

private fun scene(kind: String, n: Int, sample: Int, random: Random, images: java.io.PrintWriter) {
    val w = if (kind=="till") random.nextInt(88,124) else random.nextInt(184,265)
    val h = when (kind) {
        "ID","card" -> (w*.63).toInt()
        "book" -> (w*.72).toInt()
        "Letter" -> (w*1.29).toInt()
        "A4" -> (w*1.414).toInt()
        else -> random.nextInt(281,377)
    }
    val page = sheet(kind,n,w,h)
    val angle = random.nextDouble(-.07,.07)
    val tilt = random.nextDouble(-.08,.08)
    val cx = width/2 + random.nextInt(-8,9)
    val cy = if (kind=="clipped") h/2-31 else height/2+random.nextInt(-8,9)
    fun scale(y: Double) = 1 + tilt*y/h
    fun curve(y: Double) = if (kind=="curve") sin(y*.025)*6 else 0.0
    val truth = List(4) { i ->
        val v = if (i<2) -h*.5 else h*.5-1
        val u = (if (i==1 || i==2) w*.5-1 else -w*.5)*scale(v)+curve(v)
        CropPoint((cx+u*cos(angle)-v*sin(angle)).toFloat(),(cy+u*sin(angle)+v*cos(angle)).toFloat())
    }
    val mask = IntArray(width*height)
    val base = when (kind) { "faint" -> 220; "white" -> 238; "dark" -> 180; else -> 64 }
    val pixels = IntArray(mask.size) { i ->
        val x = i%width-cx
        val y = i/width-cy
        val v = y*cos(angle)-x*sin(angle)
        val u = (x*cos(angle)+y*sin(angle)-curve(v))/scale(v)
        val a = (u+w*.5).roundToInt()
        val b = (v+h*.5).roundToInt()
        val paper = a in 0 until w && b in 0 until h && kind!="empty" && kind!="texture"
        val color = when {
            paper -> page.getRGB(a,b)
            kind=="ambiguous" && abs(x)<146 && abs(y)<193 -> 0xaaaaaa
            else -> (base + if (kind=="texture") 15*(x/10%2) else 0) * 0x010101
        }
        if (paper) mask[i] = if (a in 5 until w-5 && b in 5 until h-5 && (color and 255)<235) 2 else 1
        val delta = random.nextInt(-4,5) + when {
            kind=="wrinkle" -> (18*cos(.18*x+.05*y)).toInt()
            sample%5==1 -> x/5
            sample%5==2 && x+y<0 -> -50
            else -> 0
        }
        fun channel(bit: Int) = (((color shr bit and 255)+delta).coerceIn(0,255) shl bit)
        0xff000000.toInt() or channel(16) or channel(8) or channel(0)
    }
    if (sample%5==3) {
        val copy = pixels.copyOf()
        for (i in 1 until pixels.lastIndex) if (i%width in 1 until width-1) {
            pixels[i] = ((copy[i-1] and 0xfefefe) shr 1) + ((copy[i+1] and 0xfefefe) shr 1) or 0xff000000.toInt()
        }
    }
    if (sample%5==4) {
        val input = BufferedImage(width,height,BufferedImage.TYPE_INT_RGB)
        input.setRGB(0,0,width,height,pixels,0,width)
        val out = ByteArrayOutputStream()
        check(ImageIO.write(input,"jpg",out))
        ImageIO.read(out.toByteArray().inputStream()).getRGB(0,0,width,height,pixels,0,width)
    }
    val start = System.nanoTime()
    val found = ImportCropDetector.detect(width,height,pixels)
    val us = (System.nanoTime()-start)/1000
    val row = "$n,$kind,${kind !in negatives},$us"
    if (found==null) println("$row,false,,,,,") else {
        val points = found.corners.map { CropPoint(it.x*(width-1),it.y*(height-1)) }
        val error = points.mapIndexed { i,p -> hypot(p.x-truth[i].x,p.y-truth[i].y) }.max()
        var hits = 0
        var area = 0
        var lost = 0
        for (i in pixels.indices) {
            val inside = points.indices.all { k ->
                val a = points[k]
                val b = points[(k+1)%4]
                (b.x-a.x)*(i/width-a.y) >= (b.y-a.y)*(i%width-a.x)
            }
            if (inside) { area++; if (mask[i]>0) hits++ } else if (mask[i]==2) lost++
        }
        val expected = mask.count { it>0 }
        println("$row,true,${hits.toDouble()/(expected+area-hits)},$error,${hits.toDouble()/expected},${1-hits.toDouble()/area},$lost")
    }
    if (kind in pages && sample<15) {
        val source = ArgbImage(width,height,pixels)
        val original = pixels.copyOf()
        for (filter in DocumentFilter.entries.take(6)) {
            val begin = System.nanoTime()
            val out = DocumentImageFilterEngine.apply(source,filter)
            val elapsed = (System.nanoTime()-begin)/1000
            check(out.width==width && out.height==height && pixels.contentEquals(original))
            var ink = 0L; var paper = 0L; var squared = 0L; var whites = 0; var black = 0
            var delta = 0L; var count = 0; var marks = 0
            for (i in mask.indices) if (mask[i]>0) {
                val value = out.pixels[i] shr 8 and 255
                if (mask[i]==2) { marks++; ink+=value } else { count++; paper+=value; squared+=value*value }
                if (value==255) whites++
                if (value==0) black++
                for (shift in 0..16 step 8) delta+=abs((out.pixels[i] shr shift and 255)-(pixels[i] shr shift and 255))
            }
            val mean = paper.toDouble()/count
            images.println("$n,$kind,$filter,$elapsed,${mean-ink.toDouble()/marks},${sqrt(squared.toDouble()/count-mean*mean)},$whites,$black,${delta.toDouble()/(count+marks)/3},${out.pixels.contentHashCode()}")
        }
    }
}

fun main(args: Array<String>) {
    val random = Random(args.getOrNull(1)?.toInt() ?: 829101)
    println("id,kind,positive,us,proposal,iou,cornerPx,retention,background,lostInk")
    java.io.File(args.first()).printWriter().use { out ->
        out.println("id,kind,filter,us,contrast,backgroundSD,white,black,meanChannelChange,hash")
        repeat(45) { sample ->
            (pages+negatives).forEachIndexed { index, kind -> scene(kind,24*sample+index,sample,random,out) }
        }
    }
}
