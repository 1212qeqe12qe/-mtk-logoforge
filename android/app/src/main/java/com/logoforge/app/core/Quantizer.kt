package com.logoforge.app.core

/**
 * 中位切分（median cut）调色板量化，输入输出均为 BGRA8888。
 * 先在 RGB555 直方图上做切分，再用 32768 项查找表做无抖动映射，
 * 与 Pillow 的 quantize(MEDIANCUT, dither=NONE) 效果接近。
 */
object Quantizer {

    const val BINS = 32768

    class Palette(
        val r: IntArray,
        val g: IntArray,
        val b: IntArray,
        val lut: ByteArray
    ) {
        val size: Int get() = r.size
    }

    private class Box(var r0: Int, var r1: Int, var g0: Int, var g1: Int, var b0: Int, var b1: Int) {
        var count: Long = 0
        var dead: Boolean = false
        fun volume(): Long = (r1 - r0 + 1).toLong() * (g1 - g0 + 1) * (b1 - b0 + 1)
        fun splittable(): Boolean = !dead && count > 1 && volume() > 1
    }

    fun build(src: ByteArray, pixels: Int, colors: Int): Palette {
        val hCount = IntArray(BINS)
        val hR = LongArray(BINS)
        val hG = LongArray(BINS)
        val hB = LongArray(BINS)

        var i = 0
        var px = 0
        var nonEmptyBins = 0
        while (px < pixels) {
            val b = src[i].toInt() and 0xFF
            val g = src[i + 1].toInt() and 0xFF
            val r = src[i + 2].toInt() and 0xFF
            val bin = ((r shr 3) shl 10) or ((g shr 3) shl 5) or (b shr 3)
            if (hCount[bin] == 0) nonEmptyBins++
            hCount[bin]++
            hR[bin] += r.toLong()
            hG[bin] += g.toLong()
            hB[bin] += b.toLong()
            i += 4
            px++
        }

        // 实际颜色比目标色数还少时直接收敛，省掉大量无意义的切分与 LUT 计算
        val n = minOf(colors, 256, maxOf(1, nonEmptyBins))

        val root = Box(0, 31, 0, 31, 0, 31)
        root.count = pixels.toLong()
        val boxes = ArrayList<Box>(n)
        boxes.add(root)

        while (boxes.size < n) {
            var target: Box? = null
            var bestScore = -1.0
            for (b in boxes) {
                if (!b.splittable()) continue
                val score = b.count.toDouble() * maxAxis(b)
                if (score > bestScore) {
                    bestScore = score
                    target = b
                }
            }
            val box = target ?: break
            val high = split(box, hCount)
            if (high == null) {
                // 这个盒子已经切不动了（例如像素全压在轴的一端），标记后跳过，
                // 否则 boxes 数量不增长会让外层 while 永远转下去。
                box.dead = true
            } else {
                boxes.add(high)
            }
        }

        val pr = IntArray(boxes.size)
        val pg = IntArray(boxes.size)
        val pb = IntArray(boxes.size)
        for (bi in boxes.indices) {
            val box = boxes[bi]
            var sumR = 0L
            var sumG = 0L
            var sumB = 0L
            var cnt = 0L
            for (r5 in box.r0..box.r1) {
                for (g5 in box.g0..box.g1) {
                    for (b5 in box.b0..box.b1) {
                        val bin = (r5 shl 10) or (g5 shl 5) or b5
                        val c = hCount[bin]
                        if (c == 0) continue
                        sumR += hR[bin]
                        sumG += hG[bin]
                        sumB += hB[bin]
                        cnt += c.toLong()
                    }
                }
            }
            if (cnt > 0) {
                pr[bi] = (sumR / cnt).toInt().coerceIn(0, 255)
                pg[bi] = (sumG / cnt).toInt().coerceIn(0, 255)
                pb[bi] = (sumB / cnt).toInt().coerceIn(0, 255)
            } else {
                pr[bi] = ((box.r0 + box.r1) * 255 / 62).coerceIn(0, 255)
                pg[bi] = ((box.g0 + box.g1) * 255 / 62).coerceIn(0, 255)
                pb[bi] = ((box.b0 + box.b1) * 255 / 62).coerceIn(0, 255)
            }
        }

        val lut = ByteArray(BINS)
        for (bin in 0 until BINS) {
            val r = (((bin shr 10) and 31) * 255) / 31
            val g = (((bin shr 5) and 31) * 255) / 31
            val b = ((bin and 31) * 255) / 31
            var bestIdx = 0
            var bestDist = Int.MAX_VALUE
            for (k in pr.indices) {
                val dr = r - pr[k]
                val dg = g - pg[k]
                val db = b - pb[k]
                val d = dr * dr + dg * dg + db * db
                if (d < bestDist) {
                    bestDist = d
                    bestIdx = k
                    if (d == 0) break
                }
            }
            lut[bin] = bestIdx.toByte()
        }
        return Palette(pr, pg, pb, lut)
    }

    private fun maxAxis(b: Box): Int = maxOf(b.r1 - b.r0, b.g1 - b.g0, b.b1 - b.b0)

    /** 沿最长轴按像素中位数切开，返回新盒（原盒被裁剪）。 */
    private fun split(box: Box, hCount: IntArray): Box? {
        val dr = box.r1 - box.r0
        val dg = box.g1 - box.g0
        val db = box.b1 - box.b0
        val axis = when {
            dr >= dg && dr >= db -> 0
            dg >= db -> 1
            else -> 2
        }
        val lo: Int
        val hi: Int
        when (axis) {
            0 -> { lo = box.r0; hi = box.r1 }
            1 -> { lo = box.g0; hi = box.g1 }
            else -> { lo = box.b0; hi = box.b1 }
        }
        if (hi <= lo) return null

        val hist = LongArray(hi - lo + 1)
        for (r5 in box.r0..box.r1) {
            for (g5 in box.g0..box.g1) {
                for (b5 in box.b0..box.b1) {
                    val bin = (r5 shl 10) or (g5 shl 5) or b5
                    val c = hCount[bin]
                    if (c == 0) continue
                    val v = when (axis) {
                        0 -> r5
                        1 -> g5
                        else -> b5
                    }
                    hist[v - lo] += c.toLong()
                }
            }
        }
        val half = box.count / 2
        var acc = 0L
        var cut = -1
        for (k in hist.indices) {
            acc += hist[k]
            if (acc >= half && hist[k] > 0) {
                cut = k
                break
            }
        }
        if (cut < 0) return null
        var splitAt = lo + cut
        if (splitAt >= hi) {
            // 中位数正好压在轴末端（纯色块、色带贴边等），退回到末端左侧
            // 最后一个非空位置，保证高盒至少有一个格子。
            var alt = -1
            for (k in hist.size - 2 downTo 0) {
                if (hist[k] > 0) {
                    alt = k
                    break
                }
            }
            if (alt < 0) return null
            splitAt = lo + alt
        }

        val lowBox: Box
        val highBox: Box
        when (axis) {
            0 -> {
                lowBox = Box(box.r0, splitAt, box.g0, box.g1, box.b0, box.b1)
                highBox = Box(splitAt + 1, box.r1, box.g0, box.g1, box.b0, box.b1)
            }
            1 -> {
                lowBox = Box(box.r0, box.r1, box.g0, splitAt, box.b0, box.b1)
                highBox = Box(box.r0, box.r1, splitAt + 1, box.g1, box.b0, box.b1)
            }
            else -> {
                lowBox = Box(box.r0, box.r1, box.g0, box.g1, box.b0, splitAt)
                highBox = Box(box.r0, box.r1, box.g0, box.g1, splitAt + 1, box.b1)
            }
        }
        lowBox.count = box.countAt(lowBox, hCount)
        highBox.count = box.countAt(highBox, hCount)

        box.r0 = lowBox.r0
        box.r1 = lowBox.r1
        box.g0 = lowBox.g0
        box.g1 = lowBox.g1
        box.b0 = lowBox.b0
        box.b1 = lowBox.b1
        box.count = lowBox.count
        return highBox
    }

    private fun Box.countAt(target: Box, hCount: IntArray): Long {
        var sum = 0L
        for (r5 in target.r0..target.r1) {
            for (g5 in target.g0..target.g1) {
                for (b5 in target.b0..target.b1) {
                    sum += hCount[(r5 shl 10) or (g5 shl 5) or b5].toLong()
                }
            }
        }
        return sum
    }

    fun remap(src: ByteArray, palette: Palette, out: ByteArray) {
        val lut = palette.lut
        val pr = palette.r
        val pg = palette.g
        val pb = palette.b
        var i = 0
        while (i < src.size) {
            val b = src[i].toInt() and 0xFF
            val g = src[i + 1].toInt() and 0xFF
            val r = src[i + 2].toInt() and 0xFF
            val idx = lut[((r shr 3) shl 10) or ((g shr 3) shl 5) or (b shr 3)].toInt()
            out[i] = pb[idx].toByte()
            out[i + 1] = pg[idx].toByte()
            out[i + 2] = pr[idx].toByte()
            out[i + 3] = 0xFF.toByte()
            i += 4
        }
    }
}
