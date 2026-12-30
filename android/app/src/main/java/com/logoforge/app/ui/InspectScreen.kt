package com.logoforge.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.logoforge.app.core.Cert
import com.logoforge.app.ui.theme.Ok
import com.logoforge.app.ui.theme.Danger
import com.logoforge.app.ui.theme.Ember
import com.logoforge.app.ui.theme.EmberSoft
import com.logoforge.app.ui.theme.Mint
import com.logoforge.app.ui.theme.Stroke
import com.logoforge.app.ui.theme.StrokeSoft
import com.logoforge.app.ui.theme.TextHi
import com.logoforge.app.ui.theme.TextLo
import com.logoforge.app.ui.theme.TextMid

@Composable
fun InspectScreen(state: UiState, vm: MainViewModel, onOpenImage: () -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 130.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            GlassCard {
                Column {
                    Text("镜像结构", color = TextHi, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "MKIMAGE 六段容器 · 内层偏移表 · 证书摘要",
                        color = TextLo,
                        fontSize = 11.5.sp
                    )
                }
            }
        }

        if (!state.hasImage) {
            item {
                GlassCard {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Spacer(Modifier.height(18.dp))
                        Icon(FiIcons.Layers, contentDescription = null, tint = Ember, modifier = Modifier.size(30.dp))
                        Spacer(Modifier.height(10.dp))
                        Text("还没有打开镜像", color = TextHi, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(4.dp))
                        Text("打开原厂 logo_a.img 即可查看完整结构", color = TextLo, fontSize = 11.5.sp)
                        Spacer(Modifier.height(14.dp))
                        GhostButton(text = "打开镜像", icon = FiIcons.Folder, onClick = onOpenImage)
                        Spacer(Modifier.height(18.dp))
                    }
                }
            }
        } else {
            item { SegmentCard(state, vm) }
            item { PayloadCard(state) }
            item { CertCard(state.cert) }
            item { RuleCard() }
        }
    }
}

@Composable
private fun SegmentCard(state: UiState, vm: MainViewModel) {
    GlassCard(padding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("段表", color = TextHi, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            Tag("${state.segments.size} 段", Mint)
        }
        Spacer(Modifier.height(10.dp))
        SectionLabel("序号 / 名称          偏移        长度        类型")
        Spacer(Modifier.height(6.dp))
        state.segments.forEach { seg ->
            val selected = seg.index == state.selectedSeg
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (selected) Ember.copy(alpha = 0.10f) else Color.Transparent)
                    .clickable { vm.selectSegment(seg.index) }
                    .padding(horizontal = 8.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "%02d".format(seg.index),
                    color = TextLo,
                    fontSize = 10.5.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.width(24.dp)
                )
                Column(Modifier.width(74.dp)) {
                    Text(
                        seg.name,
                        color = if (seg.isLogo) EmberSoft else TextHi,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (seg.isLogo) {
                        Text("${seg.frameCount} 帧", color = TextLo, fontSize = 9.5.sp)
                    }
                }
                Text(
                    fmtHex(seg.offset),
                    color = TextMid,
                    fontSize = 10.5.sp,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.width(70.dp)
                )
                Text(
                    fmtBytes(seg.dsize),
                    color = TextMid,
                    fontSize = 10.5.sp,
                    modifier = Modifier.width(64.dp)
                )
                Text(
                    seg.type,
                    color = TextLo,
                    fontSize = 10.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun PayloadCard(state: UiState) {
    val seg = state.segment
    GlassCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("内层表", color = TextHi, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            seg?.let { Tag(it.name, Ember) }
        }
        Spacer(Modifier.height(8.dp))
        if (seg == null || !seg.isLogo) {
            Text("选择一个 logo 段查看内层偏移表。", color = TextLo, fontSize = 12.sp)
            return@GlassCard
        }
        StatRow("图片数量", "${seg.frameCount} 张")
        StatRow("payload 长度", fmtBytes(seg.dsize))
        StatRow("头部长度", "12 + (count-1)×4 字节")
        StatRow("当前帧", "第 ${state.selectedFrame} 帧")
        state.frameInfo?.let { info ->
            StatRow("帧分辨率", fmtDim(info.width, info.height))
            StatRow("当前压缩", fmtBytes(info.compressed), TextHi)
            StatRow("原位预算", fmtBytes(info.budget), EmberSoft)
            val usedPct = if (info.span > 0) info.compressed * 100.0 / info.span else 0.0
            Spacer(Modifier.height(10.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xFF1B2029))
            ) {
                Box(
                    Modifier
                        .fillMaxWidth((usedPct / 100.0).toFloat().coerceIn(0f, 1f))
                        .height(6.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Ember)
                )
            }
            Spacer(Modifier.height(4.dp))
            Text("当前帧占位 ${"%.1f".format(usedPct)}%", color = TextLo, fontSize = 10.sp)
        }
    }
}

@Composable
private fun CertCard(cert: Cert.CertReport?) {
    GlassCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("证书摘要", color = TextHi, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            Tag(if (cert == null) "无 cert2" else "只诊断", if (cert == null) TextLo else Mint)
        }
        Spacer(Modifier.height(8.dp))
        if (cert == null) {
            Text("该段后面没有找到 cert2 证书段。", color = TextLo, fontSize = 12.sp)
            return@GlassCard
        }
        StatusLine(
            text = if (cert.headerOk) "头部摘要匹配（SHA-256）" else "头部摘要不匹配",
            ok = cert.headerOk
        )
        Spacer(Modifier.height(8.dp))
        cert.headerDigest?.let {
            Text("cert2 · .2.4", color = TextLo, fontSize = 10.sp)
            Text(
                Cert.hex(it).chunked(32).joinToString("\n"),
                color = TextMid,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                lineHeight = 15.sp
            )
        }
        Spacer(Modifier.height(10.dp))
        cert.imageDigest?.let {
            Text("cert2 · .2.1（厂商自定义镜像摘要）", color = TextLo, fontSize = 10.sp)
            Text(
                Cert.hex(it).chunked(32).joinToString("\n"),
                color = TextMid,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                lineHeight = 15.sp
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            "工具不重签证书：安全模式下只有 payload 变化，头部摘要仍匹配；扩容会改写 dsize，摘要必然失配。",
            color = TextLo,
            fontSize = 10.5.sp,
            lineHeight = 15.sp
        )
    }
}

@Composable
private fun RuleCard() {
    GlassCard {
        Text("LK 侧行为", color = TextHi, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        Bullet("按名字在 logo 分区顺序查找 logo1 / logo2，dsize + 0x200 后按 16 字节对齐")
        Bullet("logo1 段上限 16 MB，超出会被拒绝")
        Bullet("是否验签由 img_auth_required(分区) 与当前安全状态决定")
        Bullet("系统内写活动槽 logo_a 可能被静默忽略，刷机请用 fastboot")
        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(6.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Danger)
            )
            Spacer(Modifier.width(7.dp))
            Text("不同固件的验签策略可能不同，务必先备份", color = Danger, fontSize = 11.sp)
        }
    }
}

@Composable
private fun Bullet(text: String) {
    Row(Modifier.padding(vertical = 3.dp)) {
        Box(
            Modifier
                .padding(top = 6.dp)
                .size(4.dp)
                .clip(RoundedCornerShape(50))
                .background(Ember)
        )
        Spacer(Modifier.width(8.dp))
        Text(text, color = TextMid, fontSize = 11.5.sp, lineHeight = 17.sp)
    }
}
