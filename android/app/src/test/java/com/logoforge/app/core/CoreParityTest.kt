package com.logoforge.app.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * 与 Python 参考实现的一致性校验（纯 JVM，不需要 Android 设备）。
 *
 * 数据来源（不存在时自动跳过，不影响正常构建）：
 *   ../../_local_assets/logo_a.img   原厂镜像
 *   build/testdata/test_simple.bgra  由 Python image_to_raw() 导出的同一张图的 BGRA 帧
 * 也可用环境变量 LF_IMG / LF_RAW 覆盖。
 */
class CoreParityTest {

    private val moduleDir: File = File("").absoluteFile

    private fun resolve(local: String, env: String): File? {
        val candidate = System.getenv(env)?.takeIf { it.isNotBlank() }?.let { File(it) }
        if (candidate != null && candidate.isFile) return candidate
        val f = File(moduleDir, local)
        return if (f.isFile) f else null
    }

    private fun image() = resolve("../../_local_assets/logo_a.img", "LF_IMG")
    private fun rawFrame() = resolve("build/testdata/test_simple.bgra", "LF_RAW")

    @Test
    fun containerStructureMatchesReference() {
        val img = image()
        assumeTrue("需要 logo_a.img", img != null)
        val doc = LogoDocument(img!!.readBytes())

        assertEquals(34603008, doc.data.size)
        assertEquals(6, doc.segments.size)
        assertEquals(
            listOf("logo1", "cert1", "cert2", "logo2", "cert1", "cert2"),
            doc.segments.map { it.name }
        )
        assertEquals(
            listOf(0x0, 0x163b0, 0x16c80, 0x17270, 0x54e390, 0x54ec60),
            doc.segments.map { it.offset }
        )
        assertEquals(
            listOf(0x161a8, 0x6c5, 0x3e3, 0x536f15, 0x6c5, 0x3e3),
            doc.segments.map { it.dsize }
        )
        assertEquals(1, doc.segments.last().listEnd)

        val p1 = doc.payloadFor(0)
        assertEquals(3, p1.count)
        assertEquals(90536, p1.total)
        assertEquals(20, p1.dataOffset)
        assertEquals(27640, p1.entries()[0].size)
        assertEquals(27640, p1.budgetFor(0))

        val p2 = doc.payloadFor(3)
        assertEquals(219, p2.count)
        assertEquals(5467925, p2.total)
    }

    @Test
    fun noopRebuildIsByteIdentical() {
        val img = image()
        assumeTrue("需要 logo_a.img", img != null)
        val doc = LogoDocument(img!!.readBytes())
        val payload = doc.payloadFor(0)
        val rebuilt = payload.rebuildInplace(0, payload.streams[0])
        assertArrayEquals(payload.raw, rebuilt)

        val patched = MtContainer.patchPayload(doc.data, doc.segments[0], rebuilt)
        assertArrayEquals(doc.data, patched)
    }

    @Test
    fun replacementFitsBudgetAndAuditsClean() {
        val img = image()
        val raw = rawFrame()
        assumeTrue("需要 logo_a.img 与测试帧", img != null && raw != null)

        val doc = LogoDocument(img!!.readBytes())
        val bgra = raw!!.readBytes()
        assertEquals(14246400, bgra.size)

        val started = System.currentTimeMillis()
        val outcome = doc.buildReplacement(
            segIndex = 0,
            imgIndex = 0,
            bgra = bgra,
            width = 1272,
            height = 2800,
            autoFit = true,
            denoise = false,
            freeSpace = false,
            onProgress = {}
        )
        val cost = System.currentTimeMillis() - started

        val r = outcome.report
        println("原位替换：${r.finalSize} B / 预算 ${r.budget} B / 色数 ${r.colors} / 策略 ${r.strategy} / 耗时 ${cost}ms")

        assertEquals(27640, r.budget)
        assertTrue("压缩后 ${r.finalSize} 超出预算 ${r.budget}", r.finalSize <= r.budget)
        assertEquals(34603008, outcome.bytes.size)
        assertTrue(r.changedRanges > 0)

        val ranges = MtContainer.changedRanges(doc.data, outcome.bytes)
        val lo = doc.segments[0].dataOffset
        val hi = doc.segments[0].dataEnd
        for (range in ranges) {
            assertTrue(
                "改动越界: ${range.first}-${range.last} 不在 payload 内",
                range.first >= lo && range.last + 1 <= hi
            )
        }
    }

    @Test
    fun relayoutMovesSegmentsAndKeepsOrder() {
        val img = image()
        val raw = rawFrame()
        assumeTrue("需要 logo_a.img 与测试帧", img != null && raw != null)

        val doc = LogoDocument(img!!.readBytes())
        val outcome = doc.buildRelayout(
            segIndex = 0,
            imgIndex = 0,
            bgra = raw!!.readBytes(),
            width = 1272,
            height = 2800,
            newTotal = 1024 * 1024,
            autoFit = true,
            denoise = false,
            freeSpace = true,
            onProgress = {}
        )

        val rebuilt = LogoDocument(outcome.bytes)
        assertEquals(34603008, rebuilt.data.size)
        assertEquals(6, rebuilt.segments.size)
        assertEquals("logo1", rebuilt.segments[0].name)
        assertEquals(1024 * 1024, rebuilt.segments[0].dsize)
        assertEquals("logo2", rebuilt.segments[3].name)
        // 1 MB logo1 + 两个证书段后的 16 字节对齐位置
        assertEquals(0x1010C0, rebuilt.segments[3].offset)
        assertEquals(1, rebuilt.segments.last().listEnd)
        assertTrue(outcome.report.finalSize <= outcome.report.budget)
        println("扩容模式：流 ${outcome.report.finalSize} B / 色数 ${outcome.report.colors}")
    }
}
