package com.logoforge.app.core

/** 一份已打开的 logo 分区镜像。所有构建操作都返回全新的字节数组，不改动原镜像。 */
class LogoDocument(
    val data: ByteArray,
    val screen: Pair<Int, Int>? = null
) {

    val segments: List<Segment> = MtContainer.parse(data)
    val payloads: Map<Int, LogoPayload> = buildMap {
        for (seg in segments) {
            if (seg.isLogo()) put(seg.index, LogoPayload.parse(seg.payload, screen))
        }
    }

    data class FrameInfo(
        val segIndex: Int,
        val index: Int,
        val width: Int,
        val height: Int,
        val compressed: Int,
        val span: Int,
        val budget: Int
    )

    data class BuildReport(
        val mode: String,
        val segment: String,
        val frameIndex: Int,
        val finalSize: Int,
        val budget: Int,
        val colors: Int?,
        val strategy: String,
        val changedRanges: Int,
        val totalBytes: Int
    )

    data class BuildOutcome(val bytes: ByteArray, val report: BuildReport)

    fun logoSegments(): List<Segment> = segments.filter { it.isLogo() }

    fun payloadFor(segIndex: Int): LogoPayload =
        payloads[segIndex] ?: throw FormatException("段 $segIndex 不是 logo 图像段")

    fun frameInfo(segIndex: Int, index: Int): FrameInfo {
        val p = payloadFor(segIndex)
        val entry = p.entries()[index]
        val raw = Codec.inflate(p.streams[index])
        val (w, h) = Codec.dimsForRaw(raw.size, screen)
        return FrameInfo(segIndex, index, w, h, entry.size, entry.size, p.budgetFor(index))
    }

    fun decodeFrame(segIndex: Int, index: Int): Triple<ByteArray, Int, Int> {
        val p = payloadFor(segIndex)
        val raw = Codec.inflate(p.streams[index])
        val (w, h) = Codec.dimsForRaw(raw.size, screen)
        return Triple(raw, w, h)
    }

    /** 安全原位替换（可选腾空间）。 */
    fun buildReplacement(
        segIndex: Int,
        imgIndex: Int,
        bgra: ByteArray,
        width: Int,
        height: Int,
        autoFit: Boolean,
        denoise: Boolean,
        freeSpace: Boolean,
        onProgress: (String) -> Unit
    ): BuildOutcome {
        val seg = segments[segIndex]
        val payload = payloadFor(segIndex)
        val expected = frameInfo(segIndex, imgIndex)
        if (expected.width != width || expected.height != height) {
            throw FormatException("图像尺寸必须是 ${expected.width}x${expected.height}，当前是 ${width}x${height}")
        }

        val replacements = HashMap<Int, ByteArray>()
        val budget: Int
        if (freeSpace) {
            if (payload.count > 8) throw FormatException("该段图片太多，不能用「纯色其它帧」腾空间")
            for (i in 0 until payload.count) {
                if (i == imgIndex) continue
                onProgress("腾空间：压缩第 $i 帧…")
                val info = frameInfo(segIndex, i)
                val solid = Codec.solidBgra(info.width, info.height)
                replacements[i] = Codec.encodeBest(solid).first
            }
            var others = 0
            replacements.values.forEach { others += it.size }
            budget = payload.total - payload.dataOffset - others
            if (budget <= 0) throw FormatException("腾空间后没有可用预算")
        } else {
            budget = expected.budget
        }

        onProgress("压缩替换图…")
        val enc = BudgetEncoder.encode(bgra, width, height, budget, autoFit, denoise, onProgress)

        onProgress("重建 payload…")
        val newPayload = if (freeSpace) {
            replacements[imgIndex] = enc.stream
            payload.rebuild(replacements)
        } else {
            payload.rebuildInplace(imgIndex, enc.stream)
        }

        onProgress("写入镜像并审计…")
        val built = MtContainer.patchPayload(data, seg, newPayload)
        val ranges = MtContainer.assertOnlyPayloadChanged(data, built, seg)

        return BuildOutcome(
            built,
            BuildReport(
                mode = if (freeSpace) "腾空间 · 原位替换" else "安全原位替换",
                segment = seg.name,
                frameIndex = imgIndex,
                finalSize = enc.stream.size,
                budget = budget,
                colors = enc.colors,
                strategy = Codec.strategyName(enc.strategy),
                changedRanges = ranges.size,
                totalBytes = built.size
            )
        )
    }

    /** 扩容模式：允许 logo1 段变长，后续段整体后移。 */
    fun buildRelayout(
        segIndex: Int,
        imgIndex: Int,
        bgra: ByteArray,
        width: Int,
        height: Int,
        newTotal: Int,
        autoFit: Boolean,
        denoise: Boolean,
        freeSpace: Boolean,
        onProgress: (String) -> Unit
    ): BuildOutcome {
        val seg = segments[segIndex]
        val payload = payloadFor(segIndex)
        val expected = frameInfo(segIndex, imgIndex)
        if (expected.width != width || expected.height != height) {
            throw FormatException("图像尺寸必须是 ${expected.width}x${expected.height}，当前是 ${width}x${height}")
        }
        if (seg.name != "logo1") throw FormatException("扩容模式目前只验证了 logo1 段")
        if (newTotal < seg.dsize) {
            throw FormatException("扩容只允许变大：$newTotal 不能小于原 dsize=${seg.dsize}")
        }
        if (newTotal > 16 * 1024 * 1024) throw FormatException("超过 LK 对 logo1 的 16 MB 上限")

        val replacements = HashMap<Int, ByteArray>()
        var others = 0
        if (freeSpace) {
            if (payload.count > 8) throw FormatException("该段图片太多，不能用「纯色其它帧」腾空间")
            for (i in 0 until payload.count) {
                if (i == imgIndex) continue
                onProgress("腾空间：压缩第 $i 帧…")
                val info = frameInfo(segIndex, i)
                val solid = Codec.solidBgra(info.width, info.height)
                replacements[i] = Codec.encodeBest(solid).first
            }
            replacements.values.forEach { others += it.size }
        } else {
            for (i in payload.streams.indices) if (i != imgIndex) others += payload.streams[i].size
        }

        val budget = newTotal - payload.dataOffset - others
        if (budget <= 0) throw FormatException("new_total=$newTotal 太小，扣除内部表和其它帧后没有预算")

        onProgress("压缩替换图…")
        val enc = BudgetEncoder.encode(bgra, width, height, budget, autoFit, denoise, onProgress)

        onProgress("重排段结构…")
        replacements[imgIndex] = enc.stream
        val newPayload = payload.rebuildResized(replacements, newTotal)
        val built = MtContainer.relayout(data, segments, mapOf(segIndex to newPayload), data.size)

        return BuildOutcome(
            built,
            BuildReport(
                mode = "扩容重排",
                segment = seg.name,
                frameIndex = imgIndex,
                finalSize = enc.stream.size,
                budget = budget,
                colors = enc.colors,
                strategy = Codec.strategyName(enc.strategy),
                changedRanges = 0,
                totalBytes = built.size
            )
        )
    }

    /** 检查某个 logo 段后面紧跟的 cert2。 */
    fun certReport(segIndex: Int): Cert.CertReport? {
        val seg = segments.getOrNull(segIndex) ?: return null
        var cert2: ByteArray? = null
        for (nxt in segments.drop(segIndex + 1)) {
            if (nxt.name == "cert2") {
                cert2 = nxt.payload
                break
            }
            if (nxt.isLogo()) break
        }
        return cert2?.let { Cert.analyze(seg.rawHeader, seg.payload, it) }
    }

    fun partitionSize(): Int = data.size
}
