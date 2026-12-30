package com.logoforge.app.core

/**
 * logo1 / logo2 段内部格式：
 *
 *   +0x00 u32 count        图片数量
 *   +0x04 u32 total        整个 payload 长度（等于外层 dsize）
 *   +0x08 u32 data_offset  = 12 + (count-1)*4
 *   +0x0C u32 offsets[]    第 1..count-1 张图在 payload 内的绝对偏移
 *   数据区                 每张图是一段独立的 zlib 流，按顺序排列
 */
class LogoPayload(
    val count: Int,
    val total: Int,
    val dataOffset: Int,
    val offsets: IntArray,
    val streams: List<ByteArray>,
    val raw: ByteArray,
    val screen: Pair<Int, Int>?
) {

    data class Entry(val index: Int, val start: Int, val end: Int) {
        val size: Int get() = end - start
    }

    fun entries(): List<Entry> {
        val starts = ArrayList<Int>(count)
        starts.add(dataOffset)
        offsets.forEach { starts.add(it) }
        val ends = ArrayList<Int>(count)
        offsets.forEach { ends.add(it) }
        ends.add(total)
        return List(count) { Entry(it, starts[it], ends[it]) }
    }

    fun budgetFor(index: Int): Int {
        var others = 0
        for (i in streams.indices) if (i != index) others += streams[i].size
        return total - dataOffset - others
    }

    fun used(): Int {
        var sum = dataOffset
        streams.forEach { sum += it.size }
        return sum
    }

    /** 最严格模式：保持内部偏移表与其它帧字节完全不变，不足原 span 补 0。 */
    fun rebuildInplace(index: Int, data: ByteArray): ByteArray {
        if (index !in 0 until count) throw PayloadException("图片索引越界: $index")
        val entry = entries()[index]
        if (data.size > entry.size) {
            throw PayloadException("第 $index 张图压缩后 ${data.size} 字节，超过原 span ${entry.size} 字节")
        }
        val out = raw.copyOf()
        data.copyInto(out, entry.start)
        out.fill(0, entry.start + data.size, entry.end)
        return out
    }

    /**
     * 替换若干帧并重算内部偏移表，尾部补 0 到原 total。
     * 用于“腾空间”：其它帧被压成纯色后长度变化，必须重排偏移表。
     */
    fun rebuild(replacements: Map<Int, ByteArray>): ByteArray = rebuildInternal(replacements, total)

    /** 扩容模式：重排偏移表并把 total 改为新长度。 */
    fun rebuildResized(replacements: Map<Int, ByteArray>, newTotal: Int): ByteArray =
        rebuildInternal(replacements, newTotal)

    private fun rebuildInternal(replacements: Map<Int, ByteArray>, targetTotal: Int): ByteArray {
        val newStreams = ArrayList<ByteArray>(count)
        for (i in 0 until count) {
            val rep = replacements[i]
            if (rep != null) {
                if (i !in 0 until count) throw PayloadException("图片索引越界: $i")
                newStreams.add(rep)
            } else {
                newStreams.add(streams[i])
            }
        }
        val newOffsets = ArrayList<Int>(maxOf(0, count - 1))
        var pos = dataOffset
        for (i in 0 until count - 1) {
            pos += newStreams[i].size
            newOffsets.add(pos)
        }
        var bodyLen = 0
        newStreams.forEach { bodyLen += it.size }
        val headerLen = 12 + (count - 1) * 4
        val content = dataOffset + bodyLen
        if (content > targetTotal) {
            throw PayloadException("重建后内容 $content 字节，超过段预算 $targetTotal 字节")
        }
        val out = ByteArray(targetTotal)
        MtContainer.putU32(out, 0, count.toLong())
        MtContainer.putU32(out, 4, targetTotal.toLong())
        MtContainer.putU32(out, 8, dataOffset.toLong())
        for (i in newOffsets.indices) {
            MtContainer.putU32(out, 12 + i * 4, newOffsets[i].toLong())
        }
        var cursor = headerLen
        for (s in newStreams) {
            s.copyInto(out, cursor)
            cursor += s.size
        }
        return out
    }

    companion object {
        fun parse(payload: ByteArray, screen: Pair<Int, Int>?): LogoPayload {
            if (payload.size < 12) throw PayloadException("payload 太短")
            val count = MtContainer.u32(payload, 0).toInt()
            val total = MtContainer.u32(payload, 4).toInt()
            val dataOffset = MtContainer.u32(payload, 8).toInt()
            if (count <= 0 || count > 4096) throw PayloadException("图片数量异常: $count")
            if (total != payload.size) {
                throw PayloadException("内部 total=$total 与 dsize=${payload.size} 不一致")
            }
            val expectOff = 12 + (count - 1) * 4
            if (dataOffset != expectOff) {
                throw PayloadException("data_offset=0x${dataOffset.toString(16)}，预期 0x${expectOff.toString(16)}")
            }
            val offsets = IntArray(maxOf(0, count - 1))
            for (i in offsets.indices) {
                offsets[i] = MtContainer.u32(payload, 12 + i * 4).toInt()
            }
            val starts = ArrayList<Int>(count)
            starts.add(dataOffset)
            offsets.forEach { starts.add(it) }
            val ends = ArrayList<Int>(count)
            offsets.forEach { ends.add(it) }
            ends.add(total)
            val streams = ArrayList<ByteArray>(count)
            for (i in 0 until count) {
                val s = starts[i]
                val e = ends[i]
                if (s < dataOffset || e > total || e <= s) {
                    throw PayloadException("第 $i 张图区间非法: 0x${s.toString(16)}-0x${e.toString(16)}")
                }
                streams.add(payload.copyOfRange(s, e))
            }
            return LogoPayload(count, total, dataOffset, offsets, streams, payload, screen)
        }
    }
}

class PayloadException(message: String) : Exception(message)
