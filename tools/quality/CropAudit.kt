package org.synapseworks.pageharbor.document.crop

import kotlin.math.*
import kotlin.random.Random

/** Independent synthetic second audit. Compile alongside ImportCropGeometry.kt. */
fun main() {
    val generator = Random(8291)
    val width = 384
    val height = 512
    println("fixture,proposal,retained,background,max_corner_px")
    for (group in listOf("till", "card", "shadow", "faint", "clipped", "empty", "patch", "fine-lines")) {
        repeat(10) { sample ->
            val w = when (group) {
                "till", "clipped" -> generator.nextInt(90, 138)
                "card" -> generator.nextInt(188, 280)
                "patch" -> 110
                else -> generator.nextInt(201, 321)
            }
            val h = when (group) {
                "card" -> (w * .64f).roundToInt()
                "patch" -> 180
                else -> generator.nextInt(325, 440)
            }
            val left = (width - w) / 2 + generator.nextInt(-24, 25)
            val top = if (group == "clipped") -21 else (height - h) / 2 + generator.nextInt(-22, 23)
            val shear = generator.nextDouble(-.06,.06)
            fun x0(y: Int) = left + ((y - top - h/2) * shear).roundToInt()
            val base = if (group=="faint") 201 else generator.nextInt(44,94)
            val paper = if (group=="faint") base + generator.nextInt(17,25) else 240
            val pixels = IntArray(width * height) { i ->
                val y = i / width
                val dx = i % width - x0(y)
                val dy = y - top
                val value = when {
                    group == "empty" -> base
                    group == "fine-lines" -> if (dy % 18 in 0..1) 30 else 226
                    dx !in 0 until w || dy !in 0 until h -> base
                    group == "patch" -> paper
                    dy in 12 until h-10 && dx in 9 until w-8 && dy % 14 in 0..2 && dx % 17 < 12 -> 35
                    group == "shadow" && dx < w/3 -> base + 43
                    else -> paper
                } + generator.nextInt(-3,4)
                0xff000000.toInt() or (value * 0x010101)
            }
            val found = ImportCropDetector.detect(width,height,pixels)
            if (found == null) {
                println("$group-$sample,abstain,,,")
            } else {
                val corners = found.corners.map { (x,y) -> CropPoint(x*(width-1),y*(height-1)) }
                val error = corners.mapIndexed { i, p ->
                    val y = if (i<2) top else top+h-1
                    val x = x0(y) + if (i==1 || i==2) w-1 else 0
                    hypot(p.x-x,p.y-y)
                }.max()
                var hits = 0
                var selected = 0
                for (y in 0 until height) for (x in 0 until width) {
                    if (corners.indices.all { i ->
                            val a = corners[i]
                            val b = corners[(i+1)%4]
                            (b.x-a.x)*(y-a.y) >= (b.y-a.y)*(x-a.x)
                        }) {
                        selected++
                        if (x-x0(y) in 0 until w && y-top in 0 until h) hits++
                    }
                }
                println("$group-$sample,review,${hits.toDouble()/(w*h)},${1-hits.toDouble()/selected},$error")
            }
        }
    }
}
