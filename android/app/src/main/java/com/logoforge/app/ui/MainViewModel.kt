package com.logoforge.app.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.logoforge.app.core.Cert
import com.logoforge.app.core.FormatException
import com.logoforge.app.core.LogoDocument
import com.logoforge.app.core.Media
import com.logoforge.app.core.ThumbCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SegmentUi(
    val index: Int,
    val name: String,
    val offset: Int,
    val dsize: Int,
    val type: String,
    val listEnd: Boolean,
    val isLogo: Boolean,
    val frameCount: Int
)

data class UiState(
    val loading: Boolean = false,
    val phase: String = "",
    val fileName: String? = null,
    val totalSize: Int = 0,
    val segments: List<SegmentUi> = emptyList(),
    val selectedSeg: Int = -1,
    val selectedFrame: Int = 0,
    val frameInfo: LogoDocument.FrameInfo? = null,
    val cert: Cert.CertReport? = null,
    val replacementName: String? = null,
    val replacementUri: Uri? = null,
    val replacementPreview: Bitmap? = null,
    val replacementSize: Pair<Int, Int>? = null,
    val freeSpace: Boolean = false,
    val relayout: Boolean = false,
    val relayoutKb: Int = 1024,
    val autoFit: Boolean = true,
    val denoise: Boolean = false,
    val busy: Boolean = false,
    val result: LogoDocument.BuildOutcome? = null,
    val message: String? = null,
    val error: String? = null,
    val screen: Pair<Int, Int>? = null,
    val manualW: String = "",
    val manualH: String = ""
) {
    val hasImage: Boolean get() = segments.isNotEmpty()
    val segment: SegmentUi? get() = segments.find { it.index == selectedSeg }
    val isRelayoutEligible: Boolean get() = segment?.name == "logo1"
    val canFreeSpace: Boolean get() = (segment?.frameCount ?: 99) <= 8
}

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val doc: LogoDocument?
        get() = document

    private var document: LogoDocument? = null
    private val thumbs = ThumbCache(288)
    private val previews = ThumbCache(900)

    fun setManualResolution(w: String, h: String) {
        _state.update { it.copy(manualW = w.filter { c -> c.isDigit() }, manualH = h.filter { c -> c.isDigit() }) }
    }

    fun openImage(uri: Uri) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            _state.update {
                it.copy(
                    loading = true,
                    phase = "读取镜像…",
                    error = null,
                    result = null,
                    frameInfo = null,
                    cert = null,
                    fileName = null,
                    segments = emptyList()
                )
            }
            try {
                val name = withContext(Dispatchers.IO) { Media.displayName(ctx, uri) }
                val bytes = withContext(Dispatchers.IO) { Media.readAllBytes(ctx, uri) }
                _state.update { it.copy(phase = "解析 MKIMAGE 容器…", fileName = name, totalSize = bytes.size) }

                val s = _state.value
                val manual = if (s.manualW.isNotBlank() && s.manualH.isNotBlank()) {
                    s.manualW.toIntOrNull()?.let { w -> s.manualH.toIntOrNull()?.let { h -> w to h } }
                } else null

                val parsed = withContext(Dispatchers.Default) { LogoDocument(bytes, manual) }
                document = parsed
                thumbs.clear()
                previews.clear()

                val segs = parsed.segments.map { seg ->
                    SegmentUi(
                        index = seg.index,
                        name = seg.name,
                        offset = seg.offset,
                        dsize = seg.dsize,
                        type = seg.typeLabel(),
                        listEnd = seg.listEnd != 0,
                        isLogo = seg.isLogo(),
                        frameCount = parsed.payloads[seg.index]?.count ?: 0
                    )
                }
                val firstLogo = segs.firstOrNull { it.isLogo }
                _state.update {
                    it.copy(
                        loading = false,
                        phase = "",
                        segments = segs,
                        screen = manual,
                        selectedSeg = firstLogo?.index ?: -1,
                        selectedFrame = 0
                    )
                }
                firstLogo?.let { loadFrameInfo(parsed, it.index, 0) }
            } catch (t: Throwable) {
                document = null
                _state.update {
                    it.copy(
                        loading = false,
                        phase = "",
                        error = t.message ?: "打开镜像失败",
                        segments = emptyList()
                    )
                }
            }
        }
    }

    fun selectSegment(segIndex: Int) {
        val parsed = document ?: return
        val seg = _state.value.segments.find { it.index == segIndex } ?: return
        if (!seg.isLogo) {
            _state.update { it.copy(selectedSeg = segIndex, selectedFrame = 0, frameInfo = null, cert = null) }
            return
        }
        _state.update { it.copy(selectedSeg = segIndex, selectedFrame = 0, frameInfo = null, cert = null) }
        loadFrameInfo(parsed, segIndex, 0)
    }

    fun selectFrame(index: Int) {
        val parsed = document ?: return
        val seg = _state.value.selectedSeg
        if (seg < 0) return
        _state.update { it.copy(selectedFrame = index, frameInfo = null, result = null) }
        loadFrameInfo(parsed, seg, index)
    }

    private fun loadFrameInfo(parsed: LogoDocument, segIndex: Int, frame: Int) {
        viewModelScope.launch {
            try {
                val info = withContext(Dispatchers.Default) { parsed.frameInfo(segIndex, frame) }
                val cert = withContext(Dispatchers.Default) { parsed.certReport(segIndex) }
                _state.update {
                    if (it.selectedSeg == segIndex && it.selectedFrame == frame) {
                        it.copy(frameInfo = info, cert = cert)
                    } else it
                }
            } catch (t: Throwable) {
                _state.update { it.copy(error = t.message ?: "读取帧信息失败") }
            }
        }
    }

    fun pickReplacement(uri: Uri) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            try {
                _state.update { it.copy(busy = true, phase = "解码图片…", result = null, error = null) }
                val (name, size, preview) = withContext(Dispatchers.IO) {
                    val n = Media.displayName(ctx, uri)
                    val sz = Media.decodeBounds(ctx, uri)
                    val bmp = Media.loadScaled(ctx, uri, 720)
                    Triple(n, sz, bmp)
                }
                _state.update {
                    it.copy(
                        busy = false,
                        phase = "",
                        replacementUri = uri,
                        replacementName = name,
                        replacementSize = size,
                        replacementPreview = preview
                    )
                }
            } catch (t: Throwable) {
                _state.update { it.copy(busy = false, phase = "", error = t.message ?: "读取图片失败") }
            }
        }
    }

    fun clearReplacement() {
        _state.update {
            it.copy(replacementUri = null, replacementName = null, replacementPreview = null, replacementSize = null)
        }
    }

    fun setFreeSpace(v: Boolean) = _state.update { it.copy(freeSpace = v) }
    fun setRelayout(v: Boolean) = _state.update { it.copy(relayout = v) }
    fun setRelayoutKb(v: Int) = _state.update { it.copy(relayoutKb = v) }
    fun setAutoFit(v: Boolean) = _state.update { it.copy(autoFit = v) }
    fun setDenoise(v: Boolean) = _state.update { it.copy(denoise = v) }

    fun build() {
        val parsed = document
        val ctx = getApplication<Application>()
        val s = _state.value
        if (parsed == null) {
            _state.update { it.copy(error = "请先打开 logo 分区镜像") }
            return
        }
        val info = s.frameInfo
        if (info == null) {
            _state.update { it.copy(error = "目标帧信息还没读取完，请稍候") }
            return
        }
        val uri = s.replacementUri
        if (uri == null) {
            _state.update { it.copy(error = "请先选择要替换的图片") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(busy = true, phase = "准备…", result = null, error = null) }
            try {
                val outcome = withContext(Dispatchers.Default) {
                    val bmp = Media.loadContain(ctx, uri, info.width, info.height)
                    val bgra = Media.bitmapToBgra(bmp)
                    if (bmp.width != info.width || bmp.height != info.height) {
                        throw FormatException("图片尺寸处理异常")
                    }
                    val onProgress: (String) -> Unit = { text -> _state.update { it.copy(phase = text) } }
                    if (s.relayout && s.isRelayoutEligible) {
                        parsed.buildRelayout(
                            segIndex = info.segIndex,
                            imgIndex = info.index,
                            bgra = bgra,
                            width = info.width,
                            height = info.height,
                            newTotal = s.relayoutKb * 1024,
                            autoFit = s.autoFit,
                            denoise = s.denoise,
                            freeSpace = s.freeSpace,
                            onProgress = onProgress
                        )
                    } else {
                        parsed.buildReplacement(
                            segIndex = info.segIndex,
                            imgIndex = info.index,
                            bgra = bgra,
                            width = info.width,
                            height = info.height,
                            autoFit = s.autoFit,
                            denoise = s.denoise,
                            freeSpace = s.freeSpace && s.canFreeSpace,
                            onProgress = onProgress
                        )
                    }
                }
                _state.update { it.copy(busy = false, phase = "", result = outcome) }
            } catch (t: Throwable) {
                _state.update { it.copy(busy = false, phase = "", error = t.message ?: "构建失败") }
            }
        }
    }

    fun save() {
        val ctx = getApplication<Application>()
        val bytes = _state.value.result?.bytes ?: return
        val name = suggestFileName()
        viewModelScope.launch {
            try {
                _state.update { it.copy(busy = true, phase = "写入下载目录…") }
                withContext(Dispatchers.IO) { Media.saveToDownloads(ctx, name, bytes) }
                _state.update {
                    it.copy(busy = false, phase = "", message = "已保存到 Download/$name")
                }
            } catch (t: Throwable) {
                _state.update { it.copy(busy = false, phase = "", error = t.message ?: "导出失败") }
            }
        }
    }

    fun suggestFileName(): String {
        val s = _state.value
        val seg = s.segment?.name ?: "logo"
        val base = s.fileName?.substringBeforeLast('.') ?: "logo_a"
        return "${base}_${seg}${s.selectedFrame}_forged.img"
    }

    suspend fun thumb(seg: Int, idx: Int): Bitmap? {
        val parsed = document ?: return null
        return thumbs.get(parsed, seg, idx)
    }

    suspend fun preview(seg: Int, idx: Int): Bitmap? {
        val parsed = document ?: return null
        return previews.get(parsed, seg, idx)
    }

    fun consumeError() = _state.update { it.copy(error = null) }
    fun consumeMessage() = _state.update { it.copy(message = null) }

    fun closeImage() {
        document = null
        thumbs.clear()
        previews.clear()
        _state.value = UiState()
    }
}
