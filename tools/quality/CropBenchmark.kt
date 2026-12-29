package org.synapseworks.pageharbor.document.crop

import kotlin.math.*

// Pixel-space synthetic shapes, not photographs. Compile beside the production detector.
private const val w = 360
private const val h = 480
private fun rect(x: Float, y: Float, right: Float = 1 - x, bottom: Float = 1 - y) =
    listOf(CropPoint(x,y), CropPoint(right,y), CropPoint(right,bottom), CropPoint(x,bottom))

private fun inside(points: List<CropPoint>, x: Float, y: Float) = points.indices.all { i ->
    val a = points[i]
    val b = points[(i+1) % points.size]
    (b.x-a.x)*(y-a.y) >= (b.y-a.y)*(x-a.x)
}

fun main() {
    val scenes = listOf("a4", "fine-print", "letter-one", "letter-two", "receipt", "business-card",
        "id", "open-book", "handwriting", "table", "photo", "white-on-white", "dark", "colour",
        "low-contrast", "uneven", "shadow", "oblique", "close", "curved", "clipped", "blank",
        "ticket-offset", "ticket-sloped", "card-high", "card-left", "portrait-id", "shaded-right",
        "noisy-faint", "dim-white", "ticket-clipped", "box", "frame", "borderless", "gradient", "noise")
    println("fixture,proposal,iou,retained,background,max_corner_px,median_us,p95_us")
    val empty = setOf("blank","gradient","noise")
    val extra = setOf("ticket-offset","ticket-sloped","card-high","card-left","portrait-id",
        "shaded-right","noisy-faint","dim-white")
    for (scene in scenes) {
        val corners = when (scene) {
            "ticket-offset" -> rect(.45f,.12f,.72f,.91f)
            "ticket-sloped" -> listOf(CropPoint(.24f,.08f),CropPoint(.49f,.12f),
                CropPoint(.60f,.90f),CropPoint(.27f,.85f))
            "card-high" -> rect(.12f,.24f,.74f,.51f)
            "card-left" -> rect(.06f,.38f,.60f,.64f)
            "portrait-id" -> rect(.26f,.13f,.61f,.69f)
            "shaded-right" -> rect(.07f,.19f,.89f,.92f)
            "ticket-clipped" -> rect(.37f,-.08f,.65f,.85f)
            "box", "frame" -> rect(.28f,.33f)
            "borderless" -> rect(0f,0f)
            "receipt" -> rect(.32f,.06f)
            "fine-print" -> rect(.25f,.24f)
            "business-card" -> rect(.16f,.34f)
            "id" -> rect(.1f,.29f)
            "open-book" -> rect(.04f,.22f)
            "oblique" -> listOf(CropPoint(.21f,.1f),CropPoint(.84f,.15f),CropPoint(.92f,.86f),CropPoint(.07f,.94f))
            "close" -> rect(.012f,.02f)
            "clipped" -> rect(-.08f,.1f)
            "letter-two" -> rect(.15f,.15f)
            else -> rect(.13f,.08f)
        }
        val mask = BooleanArray(w*h)
        val pixels = IntArray(w*h) { i ->
            val x = (i%w).toFloat()/(w-1)
            val y = (i/w).toFloat()/(h-1)
            val dy = if (scene == "curved") .035f*sin(x*PI).toFloat() else 0f
            val paper = scene !in empty && inside(corners,x,y-dy) &&
                !(scene == "frame" && x in .30f.. .70f && y in .35f.. .65f)
            mask[i] = paper
            val ink = if (scene in extra) {
                val left = corners[0].x + .06
                x > left && x < corners[1].x - .04 && y > corners[0].y + .04 &&
                    y < corners[2].y - .04 && i/w%13 < 2 && i%w%17 < 12
            } else scene != "box" && x in .28f.. .72f && y in .28f.. .72f && when (scene) {
                "handwriting" -> (i/w + (3*sin(38*x)).roundToInt())%18 in 0..2
                "table" -> i%w%43==0 || i/w%21==0
                "photo" -> i%11 < 4
                "fine-print" -> i/w%14 in 0..3
                else -> i/w%26 in 0..2
            }
            val noise = ((i * 1103515245 + 12345) ushr 16) % 7 - 3
            val level = when {
                scene=="gradient" -> 110 + (110*x).toInt()
                scene=="noise" -> 196 + noise*7
                scene=="noisy-faint" -> if (!paper) 191+noise else if (ink) 35 else 213+noise
                scene=="dim-white" -> if (!paper) 227+noise else if (ink) 45 else 245+noise
                scene=="shaded-right" && paper && !ink && x > .59f -> 96
                !paper -> when (scene) {
                    "dark" -> 12
                    "low-contrast" -> 218
                    "white-on-white" -> 235
                    else -> 64
                }
                ink -> 29
                scene == "uneven" -> 170+(80*x).toInt()
                scene == "shadow" && x < .33f -> 102
                else -> 237
            }
            if (scene=="colour" && paper && !ink) 0xffffe0b0.toInt()
            else 0xff000000.toInt() or (level*0x010101)
        }
        val found = ImportCropDetector.detect(w,h,pixels)
        val micros = List(21) {
            val t = System.nanoTime()
            val next = ImportCropDetector.detect(w,h,pixels)
            val dt = (System.nanoTime()-t)/1000
            check(next==found)
            dt
        }.sorted().let { "${it[10]},${it[19]}" }
        if (found==null) {
            println("$scene,abstain,,,,,$micros")
            continue
        }
        var intersection=0
        var selected=0
        for (i in pixels.indices) if (inside(found.corners,(i%w).toFloat()/(w-1),(i/w).toFloat()/(h-1))) {
            selected++
            if (mask[i]) intersection++
        }
        val area = mask.count { it }
        val error = corners.zip(found.corners).maxOf { (a,b) -> hypot((a.x-b.x)*(w-1), (a.y-b.y)*(h-1)) }
        val hit=intersection.toDouble()
        println("$scene,review,${hit/(area+selected-intersection)},${hit/area},${1-hit/selected},$error,$micros")
    }
}
