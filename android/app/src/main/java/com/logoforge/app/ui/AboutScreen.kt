package com.logoforge.app.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.logoforge.app.ui.theme.Ember
import com.logoforge.app.ui.theme.EmberBrush
import com.logoforge.app.ui.theme.EmberSoft
import com.logoforge.app.ui.theme.Mint
import com.logoforge.app.ui.theme.Ok
import com.logoforge.app.ui.theme.TextHi
import com.logoforge.app.ui.theme.TextLo
import com.logoforge.app.ui.theme.TextMid

@Composable
fun AboutScreen() {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 130.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(28.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF241610), Color(0xFF0D0F15))))
                    .padding(20.dp)
            ) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(54.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(EmberBrush),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                FiIcons.Flame,
                                contentDescription = null,
                                tint = Color(0xFF2A1204),
                                modifier = Modifier.size(30.dp)
                            )
                        }
                        Spacer(Modifier.size(14.dp))
                        Column {
                            Text("LogoForge", color = EmberSoft, fontSize = 22.sp, fontWeight = FontWeight.Black)
                            Text("开屏锻造 · Android", color = TextLo, fontSize = 11.5.sp)
                        }
                        Spacer(Modifier.weight(1f))
                        Tag("v" + com.logoforge.app.BuildConfig.VERSION_NAME)
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(
                        "把原 Python + Tkinter 工具完整移植到 Android：\n" +
                            "解析、替换、降色、扩容全部在手机本地完成，不联网、不上传。",
                        color = TextMid,
                        fontSize = 12.sp,
                        lineHeight = 19.sp
                    )
                }
            }
        }

        item {
            GlassCard {
                Text("已验证环境", color = TextHi, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(10.dp))
                StatRow("机型", "一加 Ace 5 至尊版（PLC110）")
                StatRow("SoC", "天玑 9400+（MT6991）")
                StatRow("系统", "Android 16 / ColorOS 16")
                StatRow("logo 分区", "34,603,008 B（0x2100000）")
                StatRow("屏幕", "1272 × 2800")
                Spacer(Modifier.height(8.dp))
                Text(
                    "其它机型、其它固件请先完整备份，并按验证阶梯自行测试。",
                    color = TextLo,
                    fontSize = 10.5.sp
                )
            }
        }

        item {
            GlassCard {
                Text("实测记录", color = TextHi, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                RecordRow("01", "原样重打包", "与原厂逐字节一致")
                RecordRow("02", "logo1[0] 原位替换", "正常开机")
                RecordRow("03", "logo2[82] 原位替换", "正常开机")
                RecordRow("04", "logo1 腾空间", "正常开机")
                RecordRow("06", "logo1 扩容 64 KB", "正常显示")
                RecordRow("07", "logo1 扩容 1 MB 全彩", "正常进系统")
            }
        }

        item {
            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(8.dp)
                            .clip(RoundedCornerShape(50))
                            .background(Color(0xFFFFB020))
                    )
                    Spacer(Modifier.size(8.dp))
                    Text("风险提示", color = TextHi, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(8.dp))
                Bullet("刷机有风险，可能导致无法开机、数据丢失或需要 BROM 救砖")
                Bullet("扩容会改写 dsize，证书摘要失配；本机通过不代表你的机器也通过")
                Bullet("系统内 dd 写活动槽 logo_a 会「假成功」，必须用 fastboot flash")
                Bullet("建议先刷 logo_b 验证，确认第一屏正常后再刷 logo_a")
                Bullet("无条件保留原厂镜像，出问题第一时间回刷")
            }
        }

        item {
            GlassCard {
                Text("关于本项目", color = TextHi, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Text(
                    "LogoForge 的代码、GUI、文档与测试方案均由 AI 生成；" +
                        "实机刷写与验证由发布者完成。AI 生成内容可能存在错误，使用前请自行审阅并承担风险。",
                    color = TextMid,
                    fontSize = 11.5.sp,
                    lineHeight = 18.sp
                )
                Spacer(Modifier.height(10.dp))
                Text("仅供个人设备定制与研究使用 · MIT License", color = TextLo, fontSize = 10.5.sp)
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "github.com/1212qeqe12qe/-mtk-logoforge",
                        color = Mint,
                        fontSize = 10.5.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }
    }
}

@Composable
private fun RecordRow(id: String, title: String, result: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            id,
            color = Ember,
            fontSize = 10.5.sp,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.padding(end = 10.dp)
        )
        Text(title, color = TextHi, fontSize = 11.5.sp, modifier = Modifier.weight(1f))
        Text(result, color = Ok, fontSize = 10.5.sp)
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
        Spacer(Modifier.size(8.dp))
        Text(text, color = TextMid, fontSize = 11.5.sp, lineHeight = 17.sp)
    }
}
