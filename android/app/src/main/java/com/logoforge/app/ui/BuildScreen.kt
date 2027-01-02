package com.logoforge.app.ui

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.logoforge.app.core.LogoDocument
import com.logoforge.app.ui.theme.Danger
import com.logoforge.app.ui.theme.Ember
import com.logoforge.app.ui.theme.EmberBrush
import com.logoforge.app.ui.theme.EmberSoft
import com.logoforge.app.ui.theme.Mint
import com.logoforge.app.ui.theme.MintBrush
import com.logoforge.app.ui.theme.Ok
import com.logoforge.app.ui.theme.Stroke
import com.logoforge.app.ui.theme.StrokeSoft
import com.logoforge.app.ui.theme.TextHi
import com.logoforge.app.ui.theme.TextLo
import com.logoforge.app.ui.theme.TextMid

private val BUDGET_STEPS = intArrayOf(128, 256, 512, 768, 1024, 1536, 2048, 4096, 8192)

@Composable
fun BuildScreen(
    vm: MainViewModel,
    state: UiState,
    onOpenImage: () -> Unit,
    onPickReplacement: () -> Unit,
    onSave: () -> Unit
) {
    var showManual by rememberSaveable { mutableStateOf(false) }
    var showAllFrames by rememberSaveable { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 130.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { HeroCard() }

        item {
            OpenCard(
                state = state,
                showManual = showManual,
                onToggleManual = { showManual = !showManual },
                onManualChange = { w, h -> vm.setManualResolution(w, h) },
                onOpen = onOpenImage
            )
        }

        if (state.hasImage) {
            item {
                TargetCard(
                    vm = vm,
                    state = state,
                    onSelectSegment = vm::selectSegment,
                    onSelectFrame = vm::selectFrame,
                    onShowAll = { showAllFrames = true }
                )
            }
            item {
                ReplacementCard(
                    state = state,
                    onPick = onPickReplacement,
                    onClear = vm::clearReplacement
                )
            }
            item { OptionsCard(state = state, vm = vm) }
            item { BuildCard(state = state, vm = vm, onSave = onSave) }
        }
    }

    if (showAllFrames && state.hasImage) {
        FrameSheet(
            vm = vm,
            state = state,
            onDismiss = { showAllFrames = false },
            onSelect = {
                vm.selectFrame(it)
                showAllFrames = false
            }
        )
    }
}

@Composable
private fun HeroCard() {
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(Brush.linearGradient(listOf(Color(0xFF241610), Color(0xFF0D0F15))))
            .border(1.dp, Ember.copy(alpha = 0.18f), RoundedCornerShape(28.dp))
            .padding(18.dp)
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(EmberBrush),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(FiIcons.Flame, contentDescription = null, tint = Color(0xFF2A1204), modifier = Modifier.size(26.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("LogoForge", color = EmberSoft, fontSize = 24.sp, fontWeight = FontWeight.Black)
                    Text("开屏锻造 · MTK logo 分区", color = TextLo, fontSize = 11.5.sp)
                }
                Tag("v" + com.logoforge.app.BuildConfig.VERSION_NAME)
            }
            Spacer(Modifier.height(14.dp))
            Text(
                "解析 MKIMAGE 六段容器 · 原位替换 · 降色压缩 · 扩容重排",
                color = TextMid,
                fontSize = 11.5.sp
            )
        }
    }
}

@Composable
private fun OpenCard(
    state: UiState,
    showManual: Boolean,
    onToggleManual: () -> Unit,
    onManualChange: (String, String) -> Unit,
    onOpen: () -> Unit
) {
    GlassCard {
        SectionHeader(
            title = "分区镜像",
            subtitle = if (state.hasImage) "已解析 ${state.segments.size} 个段" else "选择 logo_a.img / logo_b.img",
            step = null,
            trailing = {
                if (state.hasImage) {
                    Tag("已载入", Ok)
                }
            }
        )
        Spacer(Modifier.height(14.dp))

        if (!state.hasImage) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(116.dp)
                    .dashedBorder(Stroke, 20.dp)
                    .clickable(onClick = onOpen),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(FiIcons.Folder, contentDescription = null, tint = Ember, modifier = Modifier.size(26.dp))
                    Spacer(Modifier.height(8.dp))
                    Text("打开 logo 分区镜像", color = TextHi, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(2.dp))
                    Text("建议先备份原厂镜像", color = TextLo, fontSize = 11.sp)
                }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF1A1F2A)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(FiIcons.Folder, contentDescription = null, tint = EmberSoft, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(11.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        state.fileName ?: "镜像",
                        color = TextHi,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(fmtBytes(state.totalSize), color = TextLo, fontSize = 11.sp)
                }
            }
            Spacer(Modifier.height(10.dp))
            DividerLine()
            Spacer(Modifier.height(8.dp))
            StatRow("分区大小", "${fmtBytes(state.totalSize)}  (${fmtHex(state.totalSize)})")
            StatRow("镜头段", state.segments.filter { it.isLogo }.joinToString(" / ") { it.name })
            state.screen?.let { StatRow("手动屏参", fmtDim(it.first, it.second)) }
        }

        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GhostButton(
                text = if (state.hasImage) "更换镜像" else "打开镜像",
                icon = FiIcons.Folder,
                onClick = onOpen
            )
            GhostButton(text = "手动分辨率", icon = FiIcons.Image, onClick = onToggleManual)
        }

        AnimatedVisibility(visible = showManual) {
            Column {
                Spacer(Modifier.height(12.dp))
                Text(
                    "未知机型可手动指定屏幕宽高，仅当解压帧长度 = 宽×高×4 时生效。",
                    color = TextLo,
                    fontSize = 10.5.sp
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    NumberField(
                        value = state.manualW,
                        placeholder = "宽 1272",
                        modifier = Modifier.weight(1f)
                    ) { onManualChange(it, state.manualH) }
                    NumberField(
                        value = state.manualH,
                        placeholder = "高 2800",
                        modifier = Modifier.weight(1f)
                    ) { onManualChange(state.manualW, it) }
                }
            }
        }
    }
}

@Composable
private fun NumberField(
    value: String,
    placeholder: String,
    modifier: Modifier = Modifier,
    onChange: (String) -> Unit
) {
    Box(
        modifier
            .height(44.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF0D1017))
            .border(1.dp, Stroke, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        BasicTextField(
            value = value,
            onValueChange = { input -> onChange(input.filter { it.isDigit() }.take(5)) },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = TextHi),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            decorationBox = { inner ->
                if (value.isEmpty()) {
                    Text(placeholder, color = TextLo, fontSize = 12.sp)
                }
                inner()
            }
        )
    }
}

@Composable
private fun TargetCard(
    vm: MainViewModel,
    state: UiState,
    onSelectSegment: (Int) -> Unit,
    onSelectFrame: (Int) -> Unit,
    onShowAll: () -> Unit
) {
    GlassCard {
        SectionHeader(title = "选择目标帧", subtitle = "logo1 通常是开机第一屏", step = 1)
        Spacer(Modifier.height(12.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            state.segments.filter { it.isLogo }.forEach { seg ->
                PillChip(
                    text = "${seg.name} · ${seg.frameCount}",
                    selected = seg.index == state.selectedSeg,
                    onClick = { onSelectSegment(seg.index) }
                )
            }
        }

        val seg = state.segment
        if (seg != null && seg.isLogo) {
            Spacer(Modifier.height(12.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(seg.frameCount) { idx ->
                    FrameTile(
                        vm = vm,
                        segIndex = seg.index,
                        index = idx,
                        selected = idx == state.selectedFrame,
                        onClick = { onSelectFrame(idx) }
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionLabel("第 ${state.selectedFrame} 帧")
                Spacer(Modifier.weight(1f))
                GhostButton(text = "全部 ${seg.frameCount} 帧", onClick = onShowAll)
            }
            Spacer(Modifier.height(6.dp))
            val info = state.frameInfo
            if (info == null) {
                Text("读取帧信息…", color = TextLo, fontSize = 11.5.sp)
            } else {
                StatRow("分辨率", fmtDim(info.width, info.height))
                StatRow("当前压缩", fmtBytes(info.compressed))
                StatRow("原位预算", fmtBytes(info.budget))
            }
        } else {
            Spacer(Modifier.height(10.dp))
            Text("这个段不是图像段，无法替换。", color = TextLo, fontSize = 12.sp)
        }
    }
}

@Composable
private fun FrameTile(
    vm: MainViewModel,
    segIndex: Int,
    index: Int,
    selected: Boolean,
    onClick: () -> Unit
) {
    val thumb by produceState<Bitmap?>(initialValue = null, segIndex, index) {
        value = vm.thumb(segIndex, index)
    }
    Box(
        Modifier
            .width(78.dp)
            .height(112.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF0B0E14))
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) Ember else StrokeSoft,
                shape = RoundedCornerShape(16.dp)
            )
            .clickable(onClick = onClick)
    ) {
        val bmp = thumb
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(4.dp)
            )
        }
        Box(
            Modifier
                .align(Alignment.BottomStart)
                .padding(6.dp)
                .clip(RoundedCornerShape(50))
                .background(Color(0xCC000000))
                .padding(horizontal = 6.dp, vertical = 2.dp)
        ) {
            Text(
                text = "#$index",
                color = if (selected) Ember else TextMid,
                fontSize = 9.5.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun ReplacementCard(
    state: UiState,
    onPick: () -> Unit,
    onClear: () -> Unit
) {
    GlassCard {
        SectionHeader(title = "替换图片", subtitle = "自动等比缩放并合成到目标尺寸", step = 2)
        Spacer(Modifier.height(12.dp))

        if (state.replacementUri == null) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(96.dp)
                    .dashedBorder(Stroke, 18.dp)
                    .clickable(onClick = onPick),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(FiIcons.Image, contentDescription = null, tint = Ember, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.height(6.dp))
                    Text("选择 PNG / JPG 图片", color = TextHi, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(width = 62.dp, height = 86.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF0B0E14)),
                    contentAlignment = Alignment.Center
                ) {
                    state.replacementPreview?.let {
                        Image(
                            bitmap = it.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize().padding(3.dp)
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        state.replacementName ?: "图片",
                        color = TextHi,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(3.dp))
                    state.replacementSize?.let {
                        Text("源尺寸 ${fmtDim(it.first, it.second)}", color = TextLo, fontSize = 11.sp)
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GhostButton(text = "更换", icon = FiIcons.Image, onClick = onPick)
                        GhostButton(text = "移除", onClick = onClear)
                    }
                }
            }
        }
    }
}

@Composable
private fun OptionsCard(state: UiState, vm: MainViewModel) {
    GlassCard {
        SectionHeader(title = "锻造参数", subtitle = "默认参数即为最安全的原位替换", step = 3)
        Spacer(Modifier.height(10.dp))

        ToggleRow(
            title = "自动降色",
            desc = "超出预算时逐步减少色数，直到压进预算",
            checked = state.autoFit,
            onCheckedChange = vm::setAutoFit
        )
        ToggleRow(
            title = "纯色其它帧（腾空间）",
            desc = if (state.canFreeSpace) {
                "把同段其它帧压成纯色，给目标帧腾出预算"
            } else {
                "该段帧数过多（>8），禁用以免破坏充电动画"
            },
            checked = state.freeSpace && state.canFreeSpace,
            enabled = state.canFreeSpace,
            onCheckedChange = vm::setFreeSpace
        )
        ToggleRow(
            title = "中值降噪",
            desc = "先做 3×3 中值滤波，照片类图片更容易压小",
            checked = state.denoise,
            onCheckedChange = vm::setDenoise
        )
        ToggleRow(
            title = "扩容模式（logo1）",
            desc = if (state.isRelayoutEligible) {
                "改写 dsize 并把后续段整体后移，可放全彩大图"
            } else {
                "仅 logo1 段支持，当前段不可用"
            },
            checked = state.relayout && state.isRelayoutEligible,
            enabled = state.isRelayoutEligible,
            onCheckedChange = vm::setRelayout
        )

        if (state.isRelayoutEligible && !state.relayout) {
            val budget = state.frameInfo?.budget
            if (budget != null && budget < 64 * 1024) {
                Text(
                    "当前帧原位预算只有 ${fmtBytes(budget)}，彩色图会被降成单色，想要彩色请打开扩容。",
                    color = TextLo,
                    fontSize = 10.5.sp,
                    lineHeight = 15.sp,
                    modifier = Modifier.padding(start = 2.dp, top = 2.dp, bottom = 4.dp)
                )
            }
        }

        AnimatedVisibility(visible = state.relayout && state.isRelayoutEligible) {
            Column {
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionLabel("logo1 段总大小")
                    Spacer(Modifier.weight(1f))
                    Text(budgetLabel(state.relayoutKb), color = Ember, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
                val idx = BUDGET_STEPS.indexOf(state.relayoutKb).coerceAtLeast(0)
                Slider(
                    value = idx.toFloat(),
                    onValueChange = { vm.setRelayoutKb(BUDGET_STEPS[it.toInt().coerceIn(0, BUDGET_STEPS.size - 1)]) },
                    valueRange = 0f..(BUDGET_STEPS.size - 1).toFloat(),
                    steps = BUDGET_STEPS.size - 2,
                    colors = SliderDefaults.colors(
                        thumbColor = Ember,
                        activeTrackColor = Ember,
                        inactiveTrackColor = Color(0xFF232833)
                    )
                )
                Text(
                    "扩容会修改段头 dsize，证书摘要必然失配；本机验证通过，但不保证其它机器。刷前务必备份原厂镜像。",
                    color = Color(0xFFFFB020),
                    fontSize = 10.5.sp,
                    lineHeight = 15.sp
                )
            }
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    desc: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                color = if (enabled) TextHi else TextLo,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                desc,
                color = TextLo.copy(alpha = if (enabled) 1f else 0.6f),
                fontSize = 10.5.sp,
                lineHeight = 15.sp
            )
        }
        Spacer(Modifier.width(10.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color(0xFF2A1204),
                checkedTrackColor = Ember,
                uncheckedThumbColor = TextMid,
                uncheckedTrackColor = Color(0xFF232833),
                uncheckedBorderColor = Stroke
            )
        )
    }
}

@Composable
private fun BuildCard(state: UiState, vm: MainViewModel, onSave: () -> Unit) {
    GlassCard {
        SectionHeader(title = "锻造镜像", subtitle = "构建后先刷 logo_b 验证更稳", step = 4)
        Spacer(Modifier.height(14.dp))

        ForgeButton(
            text = if (state.busy) "锻造中…" else "开始锻造",
            icon = FiIcons.Flame,
            enabled = !state.busy && state.replacementUri != null && state.frameInfo != null && !state.loading,
            onClick = vm::build
        )

        if (state.busy) {
            Spacer(Modifier.height(14.dp))
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(50)),
                color = Ember,
                trackColor = Color(0xFF1C212B)
            )
            Spacer(Modifier.height(8.dp))
            Text(state.phase.ifBlank { "处理中…" }, color = TextMid, fontSize = 11.5.sp)
        }

        val result = state.result
        if (result != null) {
            Spacer(Modifier.height(16.dp))
            GradientDivider()
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Tag("构建完成", Ok)
                Spacer(Modifier.width(8.dp))
                Tag(result.report.mode, Mint)
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricCell("压缩后", fmtBytes(result.report.finalSize), TextHi, Modifier.weight(1f))
                MetricCell("预算", fmtBytes(result.report.budget), TextMid, Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricCell(
                    "色数",
                    result.report.colors?.let { "$it 色" } ?: "全彩",
                    if (result.report.colors == null) Mint else Ember,
                    Modifier.weight(1f)
                )
                MetricCell("策略", result.report.strategy, TextMid, Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricCell("输出", fmtBytes(result.report.totalBytes), TextHi, Modifier.weight(1f))
                MetricCell(
                    "审计",
                    if (result.report.mode == "扩容重排") "已重排" else "${result.report.changedRanges} 段差异",
                    Ok,
                    Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusLine("payload 之外字节未被改动", true)
            }
            val lostColors = result.report.colors
            if (lostColors != null && lostColors <= 8 && state.isRelayoutEligible && !state.relayout) {
                Spacer(Modifier.height(12.dp))
                DowngradeHint(
                    colors = lostColors,
                    budget = result.report.budget,
                    onRetry = {
                        vm.setRelayout(true)
                        vm.build()
                    }
                )
            }
            Spacer(Modifier.height(12.dp))
            SaveButton(onSave)
            Spacer(Modifier.height(12.dp))
            FastbootHint(state)
        }
    }
}

@Composable
private fun DowngradeHint(colors: Int, budget: Int, onRetry: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Ember.copy(alpha = 0.10f))
            .border(1.dp, Ember.copy(alpha = 0.40f), RoundedCornerShape(16.dp))
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Filled.Warning,
                contentDescription = null,
                tint = Ember,
                modifier = Modifier.size(15.dp)
            )
            Spacer(Modifier.width(7.dp))
            Text("已降色到 $colors 色，画面明显损失", color = Ember, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "原位预算只有 ${fmtBytes(budget)}，彩色图放不下。开启扩容模式（1 MB）可以保留全彩，" +
                "代价是改写段结构、证书摘要失配。",
            color = TextMid,
            fontSize = 11.sp,
            lineHeight = 16.sp
        )
        Spacer(Modifier.height(10.dp))
        Box(
            Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(EmberBrush)
                .clickable(onClick = onRetry)
                .padding(horizontal = 14.dp, vertical = 8.dp)
        ) {
            Text("开启扩容并重试", color = Color(0xFF2A1204), fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun SaveButton(onSave: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.975f else 1f, label = "save")
    Box(
        Modifier
            .fillMaxWidth()
            .height(50.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(16.dp))
            .background(MintBrush)
            .clickable(interactionSource = interaction, indication = null, onClick = onSave),
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(FiIcons.Save, contentDescription = null, tint = Color(0xFF04130F), modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("保存到 Download 目录", color = Color(0xFF04130F), fontSize = 14.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun FastbootHint(state: UiState) {
    val clipboard = LocalClipboardManager.current
    val seg = state.segment?.name ?: "logo_a"
    val cmd = "fastboot flash $seg ${state.fileName ?: "logo_a.img"}"
    BorderBox {
        Column {
            Text("刷入命令（bootloader 模式）", color = TextLo, fontSize = 10.sp)
            Spacer(Modifier.height(5.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    cmd,
                    color = EmberSoft,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 2,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF1B2029))
                        .clickable { clipboard.setText(AnnotatedString(cmd)) }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text("复制", color = TextHi, fontSize = 10.5.sp, fontWeight = FontWeight.Medium)
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "系统内 dd/dd if 写活动槽 logo_a 会被静默忽略，必须用 fastboot。",
                color = TextLo,
                fontSize = 10.sp,
                lineHeight = 14.sp
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FrameSheet(
    vm: MainViewModel,
    state: UiState,
    onDismiss: () -> Unit,
    onSelect: (Int) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val seg = state.segment ?: return
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF0C0F15),
        contentColor = TextHi
    ) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${seg.name} · ${seg.frameCount} 帧", color = TextHi, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                Tag("点击选择")
            }
            Spacer(Modifier.height(12.dp))
            LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 32.dp),
                modifier = Modifier.fillMaxWidth().height(520.dp)
            ) {
                items((0 until seg.frameCount).toList()) { idx ->
                    FrameTile(
                        vm = vm,
                        segIndex = seg.index,
                        index = idx,
                        selected = idx == state.selectedFrame,
                        onClick = { onSelect(idx) }
                    )
                }
            }
        }
    }
}


