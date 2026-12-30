package com.logoforge.app.core

import java.util.zip.Deflater
import java.util.zip.Inflater

class ImageCodecException(message: String) : Exception(message)

/**
 * BGRA8888 + zlib 编解码与预算压缩。
 * 原始帧格式：BGRA、自上而下、Alpha=0xFF。
 */
object Codec {

    val KNOWN_DIMS: Map<Int, Pair<Int, Int>> = mapOf(
        14246400 to (1272 to 2800),
        10419840 to (1080 to 2412),
        15984 to (54 to 74),
        7056 to (42 to 42)
    )

    // java.util.zip.Deflater 只暴露 3 种策略，没有 zlib 的 Z_RLE
    val STRATEGIES = intArrayOf(Deflater.DEFAULT_STRATEGY, Deflater.FILTERED)

    fun strategyName(st: Int): String = when (st) {
        Deflater.DEFAULT_STRATEGY -> "DEFAULT"
        Deflater.FILTERED -> "FILTERED"
        Deflater.HUFFMAN_ONLY -> "HUFFMAN"
        else -> "UNKNOWN"
    }

    fun dimsForRaw(rawLen: Int, screen: Pair<Int, Int>?): Pair<Int, Int> {
        if (screen != null && rawLen == screen.first * screen.second * 4) return screen
        KNOWN_DIMS[rawLen]?.let { return it }
        if (rawLen % 4 != 0) throw ImageCodecException("原始数据长度 $rawLen 不是 4 的倍数，不是 BGRA8888")
        throw ImageCodecException(
            "无法推断分辨率（原始长度 $rawLen，${rawLen / 4} 像素）。\n" +
                "如果这是未知机型，请在打开镜像时填写屏幕宽/高（例如 1240x2772）。"
        )
    }

    fun inflate(src: ByteArray): ByteArray {
        val inf = Inflater()
        inf.setInput(src)
        var buf = ByteArray(maxOf(1 shl 16, minOf(src.size.toLong() * 8, 1L shl 24).toInt()))
        var len = 0
        try {
            while (!inf.finished()) {
                if (len == buf.size) {
                    if (buf.size >= 64 * 1024 * 1024) throw ImageCodecException("解压输出超过 64 MB，镜像异常")
                    buf = buf.copyOf(buf.size * 2)
                }
                val n = inf.inflate(buf, len, buf.size - len)
                len += n
                if (n == 0) {
                    if (inf.needsDictionary()) throw ImageCodecException("zlib 流需要预设字典")
                    if (inf.needsInput()) throw ImageCodecException("zlib 流不完整")
                }
            }
        } finally {
            inf.end()
        }
        return if (len == buf.size) buf else buf.copyOf(len)
    }

    fun deflate(raw: ByteArray, strategy: Int = Deflater.DEFAULT_STRATEGY): ByteArray {
        val d = Deflater(9, false)
        d.setStrategy(strategy)
        d.setInput(raw)
        d.finish()
        var out = ByteArray(maxOf(1 shl 16, raw.size / 3))
        var len = 0
        try {
            while (!d.finished()) {
                if (len == out.size) out = out.copyOf(out.size + (out.size shr 1))
                len += d.deflate(out, len, out.size - len)
            }
        } finally {
            d.end()
        }
        return if (len == out.size) out else out.copyOf(len)
    }

    /** 返回 (最小压缩流, 使用的 strategy)。 */
    fun encodeBest(bgra: ByteArray): Pair<ByteArray, Int> {
        var best = deflate(bgra, Deflater.DEFAULT_STRATEGY)
        var bestSt = Deflater.DEFAULT_STRATEGY
        for (st in STRATEGIES) {
            if (st == Deflater.DEFAULT_STRATEGY) continue
            val d = deflate(bgra, st)
            if (d.size < best.size) {
                best = d
                bestSt = st
            }
        }
        return best to bestSt
    }

    fun solidBgra(w: Int, h: Int, r: Int = 16, g: Int = 16, b: Int = 16): ByteArray {
        val out = ByteArray(w * h * 4)
        var i = 0
        while (i < out.size) {
            out[i] = b.toByte()
            out[i + 1] = g.toByte()
            out[i + 2] = r.toByte()
            out[i + 3] = 0xFF.toByte()
            i += 4
        }
        return out
    }

    /** 3x3 中值滤波（仅 RGB），用于降低照片噪点后再降色。 */
    fun median3(src: ByteArray, w: Int, h: Int): ByteArray {
        val out = src.copyOf()
        val r = IntArray(9)
        val g = IntArray(9)
        val b = IntArray(9)
        for (y in 0 until h) {
            val y0 = if (y > 0) y - 1 else 0
            val y1 = if (y < h - 1) y + 1 else h - 1
            for (x in 0 until w) {
                val x0 = if (x > 0) x - 1 else 0
                val x1 = if (x < w - 1) x + 1 else w - 1
                var k = 0
                for (yy in y0..y1) {
                    for (xx in x0..x1) {
                        val o = (yy * w + xx) * 4
                        b[k] = src[o].toInt() and 0xFF
                        g[k] = src[o + 1].toInt() and 0xFF
                        r[k] = src[o + 2].toInt() and 0xFF
                        k++
                    }
                }
                val o = (y * w + x) * 4
                out[o] = median(b, k).toByte()
                out[o + 1] = median(g, k).toByte()
                out[o + 2] = median(r, k).toByte()
                out[o + 3] = 0xFF.toByte()
            }
        }
        return out
    }

    private fun median(a: IntArray, n: Int): Int {
        // n <= 9，插入排序足够快
        for (i in 1 until n) {
            val v = a[i]
            var j = i - 1
            while (j >= 0 && a[j] > v) {
                a[j + 1] = a[j]
                j--
            }
            a[j + 1] = v
        }
        return a[n / 2]
    }
}

data class EncodeOutcome(
    val stream: ByteArray,
    val colors: Int?,
    val strategy: Int
)

/**
 * 预算压缩：先用原始彩帧全量压缩；超预算时按“抽行采样”估算所需色数，
 * 避免在手机上对 14 MB 帧反复做十几次全量降色压缩。
 */
object BudgetEncoder {

    val COLOR_STEPS = intArrayOf(256, 128, 96, 64, 48, 32, 24, 16, 12, 8, 6, 4, 3, 2)

    fun encode(
        bgra: ByteArray,
        width: Int,
        height: Int,
        budget: Int,
        autoFit: Boolean,
        denoise: Boolean,
        onProgress: (String) -> Unit
    ): EncodeOutcome {
        onProgress("全彩压缩…")
        val source = if (denoise) Codec.median3(bgra, width, height) else bgra

        val first = Codec.deflate(source, Deflater.DEFAULT_STRATEGY)
        if (first.size <= budget) return EncodeOutcome(first, null, Deflater.DEFAULT_STRATEGY)

        if (!autoFit) {
            throw ImageCodecException("压缩后 ${first.size} 字节，超过预算 $budget 字节")
        }

        onProgress("估算预算…")
        val rows = sampleRows(height)
        val factor = height.toDouble() / rows
        val sample = sampleImage(source, width, height, rows)

        var chosen = -1
        for ((i, colors) in COLOR_STEPS.withIndex()) {
            val pal = Quantizer.build(sample, width * rows, colors)
            val q = ByteArray(sample.size)
            Quantizer.remap(sample, pal, q)
            val est = Codec.deflate(q, Deflater.DEFAULT_STRATEGY).size * factor
            if (est <= budget * 0.95) {
                chosen = i
                break
            }
        }
        if (chosen < 0) chosen = COLOR_STEPS.size - 1

        var lastSize = 0
        var attempt = 0
        var idx = chosen
        while (idx < COLOR_STEPS.size && attempt < 3) {
            val colors = COLOR_STEPS[idx]
            onProgress("降色至 $colors 色…")
            val pal = Quantizer.build(source, width * height, colors)
            val q = ByteArray(source.size)
            Quantizer.remap(source, pal, q)
            var best = Codec.deflate(q, Deflater.DEFAULT_STRATEGY)
            var bestSt = Deflater.DEFAULT_STRATEGY
            val filtered = Codec.deflate(q, Deflater.FILTERED)
            if (filtered.size < best.size) {
                best = filtered
                bestSt = Deflater.FILTERED
            }
            lastSize = best.size
            if (best.size <= budget) {
                return EncodeOutcome(best, colors, bestSt)
            }
            idx++
            attempt++
        }
        throw ImageCodecException(
            "降色到 2 色仍需 $lastSize 字节，超过预算 $budget 字节。\n" +
                "请换更简单的图（大块纯色 / 无渐变 / 无噪点），或开启扩容模式。"
        )
    }

    private fun sampleRows(height: Int): Int = when {
        height <= 600 -> height
        else -> maxOf(240, height / maxOf(1, height / 400))
    }

    private fun sampleImage(src: ByteArray, width: Int, height: Int, rows: Int): ByteArray {
        if (rows >= height) return src
        val stride = height.toDouble() / rows
        val out = ByteArray(width * rows * 4)
        var dst = 0
        for (r in 0 until rows) {
            val y = minOf(height - 1, (r * stride).toInt())
            val off = y * width * 4
            System.arraycopy(src, off, out, dst, width * 4)
            dst += width * 4
        }
        return out
    }
}
