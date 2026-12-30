package com.logoforge.app.core

/**
 * 联发科 MKIMAGE 容器解析（logo 等分区使用）。
 *
 * 外层格式（每段 0x200 字节头 + dsize 字节数据，段间按 align_size 对齐）:
 *   +0x00 u32 magic       = 0x58881688
 *   +0x04 u32 dsize       数据长度（不含头）
 *   +0x08 char name[32]   段名，如 logo1 / cert1 / logo2
 *   +0x28 u32 maddr
 *   +0x2C u32 mode
 *   +0x30 u32 ext_magic   = 0x58891689
 *   +0x34 u32 hdr_size    = 0x200
 *   +0x3C u32 img_type    0=普通图像, 0x2000000=根证书, 0x2000002=摘要证书
 *   +0x40 u32 img_list_end 最后一段为 1
 *   +0x44 u32 align_size  通常 16
 */
object MtContainer {
    const val MAGIC = 0x58881688L
    const val EXT_MAGIC = 0x58891689L
    const val HEADER_SIZE = 0x200

    const val OFF_MAGIC = 0x00
    const val OFF_DSIZE = 0x04
    const val OFF_NAME = 0x08
    const val OFF_EXT_MAGIC = 0x30
    const val OFF_HDR_SIZE = 0x34
    const val OFF_IMG_TYPE = 0x3C
    const val OFF_LIST_END = 0x40
    const val OFF_ALIGN = 0x44

    fun u32(b: ByteArray, off: Int): Long =
        (b[off].toLong() and 0xFFL) or
            ((b[off + 1].toLong() and 0xFFL) shl 8) or
            ((b[off + 2].toLong() and 0xFFL) shl 16) or
            ((b[off + 3].toLong() and 0xFFL) shl 24)

    fun putU32(b: ByteArray, off: Int, v: Long) {
        b[off] = (v and 0xFF).toByte()
        b[off + 1] = ((v ushr 8) and 0xFF).toByte()
        b[off + 2] = ((v ushr 16) and 0xFF).toByte()
        b[off + 3] = ((v ushr 24) and 0xFF).toByte()
    }

    fun alignUp(value: Int, align: Int): Int {
        if (align <= 1) return value
        return (value + align - 1) / align * align
    }

    fun parse(data: ByteArray): List<Segment> {
        val segments = ArrayList<Segment>()
        var offset = 0
        val total = data.size
        var index = 0
        while (offset + HEADER_SIZE <= total) {
            if (u32(data, offset + OFF_MAGIC) != MAGIC) break
            val ext = u32(data, offset + OFF_EXT_MAGIC)
            if (ext != EXT_MAGIC) {
                throw FormatException("段 $index @0x${offset.toString(16)}: ext_magic=0x${ext.toString(16)} 不正确")
            }
            val hdrSize = u32(data, offset + OFF_HDR_SIZE)
            if (hdrSize != HEADER_SIZE.toLong()) {
                throw FormatException("段 $index @0x${offset.toString(16)}: hdr_size=0x${hdrSize.toString(16)}")
            }
            val dsize = u32(data, offset + OFF_DSIZE).toInt()
            val nameBytes = data.copyOfRange(offset + OFF_NAME, offset + OFF_NAME + 32)
            val name = decodeName(nameBytes)
            val imgType = u32(data, offset + OFF_IMG_TYPE)
            val listEnd = u32(data, offset + OFF_LIST_END).toInt()
            val alignRaw = u32(data, offset + OFF_ALIGN).toInt()
            val align = if (alignRaw == 0) 16 else alignRaw
            if (align > 0x1000) throw FormatException("段 $index: align_size=$align 异常")
            val dataOffset = offset + HEADER_SIZE
            if (dataOffset + dsize > total) {
                throw FormatException("段 $index $name: 数据越界 0x${dataOffset.toString(16)}+0x${dsize.toString(16)}")
            }
            segments.add(
                Segment(
                    index = index,
                    offset = offset,
                    dsize = dsize,
                    name = name,
                    imgType = imgType,
                    listEnd = listEnd,
                    align = align,
                    rawHeader = data.copyOfRange(offset, offset + HEADER_SIZE),
                    payload = data.copyOfRange(dataOffset, dataOffset + dsize)
                )
            )
            if (listEnd != 0) break
            offset = alignUp(dataOffset + dsize, align)
            index++
        }
        if (segments.isEmpty()) throw FormatException("没有找到任何 MKIMAGE 段")
        if (segments.last().listEnd == 0) throw FormatException("最后一段没有 img_list_end=1，容器不完整")
        return segments
    }

    private fun decodeName(bytes: ByteArray): String {
        val end = bytes.indexOf(0.toByte()).takeIf { it >= 0 } ?: bytes.size
        return String(bytes, 0, end, Charsets.US_ASCII)
    }

    /** 安全模式：只替换某段 payload，段尾补 0，其余字节保持原样。 */
    fun patchPayload(factory: ByteArray, segment: Segment, newPayload: ByteArray): ByteArray {
        if (newPayload.size > segment.dsize) {
            throw FormatException("${segment.name} 新 payload ${newPayload.size} 字节，超过原 dsize ${segment.dsize} 字节")
        }
        val buf = factory.copyOf()
        newPayload.copyInto(buf, segment.dataOffset)
        if (newPayload.size < segment.dsize) {
            buf.fill(0, segment.dataOffset + newPayload.size, segment.dataOffset + segment.dsize)
        }
        return buf
    }

    /** UnSafe 模式：按顺序重排所有段，允许目标段 dsize 变长，其它段整体后移。 */
    fun relayout(
        factory: ByteArray,
        segments: List<Segment>,
        newPayloads: Map<Int, ByteArray>,
        partitionSize: Int = factory.size
    ): ByteArray {
        val out = ByteArray(partitionSize)
        var offset = 0
        for (seg in segments) {
            val payload = newPayloads[seg.index] ?: seg.payload
            val header = seg.rawHeader.copyOf()
            putU32(header, OFF_DSIZE, payload.size.toLong())
            if (offset + HEADER_SIZE + payload.size > partitionSize) {
                throw FormatException("relayout 越界: ${seg.name} @0x${offset.toString(16)} + ${payload.size} > 0x${partitionSize.toString(16)}")
            }
            header.copyInto(out, offset)
            payload.copyInto(out, offset + HEADER_SIZE)
            offset = alignUp(offset + HEADER_SIZE + payload.size, seg.align)
        }
        val parsed = parse(out)
        if (parsed.size != segments.size) {
            throw FormatException("relayout 后段数量变化: ${parsed.size} != ${segments.size}")
        }
        for (i in segments.indices) {
            val old = segments[i]
            val new = parsed[i]
            if (old.name != new.name) throw FormatException("relayout 后段顺序变化: ${old.name} != ${new.name}")
            val expected = newPayloads[old.index]
            if (expected != null && new.dsize != expected.size) {
                throw FormatException("${old.name} 的 dsize 没有正确更新")
            }
        }
        return out
    }

    /** 返回连续的不同字节区间，用于构建后审计。 */
    fun changedRanges(a: ByteArray, b: ByteArray): List<IntRange> {
        if (a.size != b.size) throw FormatException("文件长度不一致: ${a.size} != ${b.size}")
        val ranges = ArrayList<IntRange>()
        var start = -1
        for (i in a.indices) {
            if (a[i] != b[i]) {
                if (start < 0) start = i
            } else if (start >= 0) {
                ranges.add(start until i)
                start = -1
            }
        }
        if (start >= 0) ranges.add(start until a.size)
        return ranges
    }

    /** 审计：任何改动都必须落在指定段的 payload 区间内。 */
    fun assertOnlyPayloadChanged(factory: ByteArray, built: ByteArray, segment: Segment): List<IntRange> {
        val ranges = changedRanges(factory, built)
        val lo = segment.dataOffset
        val hi = segment.dataEnd
        val bad = ranges.filter { it.first < lo || it.last + 1 > hi }
        if (bad.isNotEmpty()) {
            val desc = bad.take(5).joinToString { "0x${it.first.toString(16)}-0x${(it.last + 1).toString(16)}" }
            throw FormatException("检测到 payload 之外的字节被改动: $desc")
        }
        return ranges
    }
}

class FormatException(message: String) : Exception(message)

data class Segment(
    val index: Int,
    val offset: Int,
    val dsize: Int,
    val name: String,
    val imgType: Long,
    val listEnd: Int,
    val align: Int,
    val rawHeader: ByteArray,
    val payload: ByteArray
) {
    val dataOffset: Int get() = offset + MtContainer.HEADER_SIZE
    val dataEnd: Int get() = dataOffset + dsize

    fun isLogo(): Boolean = (name == "logo1" || name == "logo2") && imgType == 0L

    fun typeLabel(): String = when (imgType) {
        0L -> "图像"
        0x2000000L -> "根证书"
        0x2000002L -> "摘要证书"
        else -> "0x${imgType.toString(16)}"
    }
}
