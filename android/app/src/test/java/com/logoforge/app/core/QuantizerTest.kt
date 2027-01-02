package com.logoforge.app.core

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 量化器边界回归测试。
 *
 * 曾经的 bug：像素全部落在 5:5:5 最长轴末端时（纯白、浅色底），中位切分点会等于
 * 轴最大值，split() 返回 null，外层 while 不增长，导致点「开始锻造」后永远卡住。
 */
class QuantizerTest {

    private fun solid(w: Int, h: Int, r: Int, g: Int, b: Int): ByteArray {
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

    @Test(timeout = 10_000)
    fun pureWhiteDoesNotHang() {
        val w = 64
        val h = 64
        val pal = Quantizer.build(solid(w, h, 255, 255, 255), w * h, 32)
        assertTrue("调色板数量异常: ${pal.size}", pal.size in 1..32)
        val out = ByteArray(w * h * 4)
        Quantizer.remap(solid(w, h, 255, 255, 255), pal, out)
        assertTrue("纯白重映射后应保持白色", (out[0].toInt() and 0xFF) > 200)
    }

    @Test(timeout = 10_000)
    fun pureBlackDoesNotHang() {
        val w = 64
        val h = 64
        val pal = Quantizer.build(solid(w, h, 0, 0, 0), w * h, 256)
        assertTrue(pal.size in 1..256)
    }

    @Test(timeout = 10_000)
    fun twoColorCheckerboardDoesNotHang() {
        val w = 64
        val h = 64
        val src = ByteArray(w * h * 4)
        for (p in 0 until w * h) {
            val v = if (p % 2 == 0) 0xFF else 0x00
            src[p * 4] = v.toByte()
            src[p * 4 + 1] = v.toByte()
            src[p * 4 + 2] = v.toByte()
            src[p * 4 + 3] = 0xFF.toByte()
        }
        val pal = Quantizer.build(src, w * h, 32)
        assertTrue(pal.size in 1..32)
    }

    @Test(timeout = 20_000)
    fun gradientStaysWithinRequestedColors() {
        val w = 128
        val h = 128
        val src = ByteArray(w * h * 4)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val o = (y * w + x) * 4
                src[o] = (x * 2).toByte()
                src[o + 1] = (y * 2).toByte()
                src[o + 2] = ((x + y)).toByte()
                src[o + 3] = 0xFF.toByte()
            }
        }
        val pal = Quantizer.build(src, w * h, 24)
        assertTrue("渐变图色数 ${pal.size} 超出请求", pal.size <= 24)
        assertTrue(pal.size >= 2)
    }
}
