package com.roamcinema.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.roamcinema.app.domain.AppPhase
import com.roamcinema.app.domain.ErrorKind

/** 启动或连续播放失败时的停顿页：说清楚哪一步没走通，然后给一个下一步。 */
@Composable
internal fun ErrorScreen(
    state: RoamUiState,
    onRetry: () -> Unit,
    onSettings: () -> Unit,
) {
    val startupError = state.errorKind == ErrorKind.STARTUP
    BoxWithConstraints(Modifier.fillMaxSize().background(Ink)) {
        val wide = maxWidth >= 600.dp
        val shortHeight = maxHeight < 560.dp
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val glow = Offset(w * 0.10f, h * 0.93f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Coral.copy(alpha = 0.20f), Coral.copy(alpha = 0.04f), Color.Transparent),
                    center = glow, radius = w * 0.95f,
                ),
                center = glow, radius = w * 0.95f,
            )
            val ring = Offset(w * 0.96f, h * 0.12f)
            for (i in 0..2) {
                drawCircle(color = Ivory.copy(alpha = 0.05f), center = ring, radius = w * (0.22f + i * 0.11f), style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
            }
            drawLine(Color(0x18F2EBDD), Offset(w * 0.06f, 0f), Offset(w * 0.06f, h), 1.dp.toPx())
        }
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .statusBarsPadding().navigationBarsPadding()
                .padding(horizontal = if (wide) 52.dp else 28.dp, vertical = if (shortHeight) 14.dp else 20.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                BrandLockup()
                Spacer(Modifier.weight(1f))
                Text(if (startupError) "入口未连上" else "放映中断", style = RoamType.eyebrow.copy(color = CoralSoft))
            }
            Spacer(Modifier.height(if (shortHeight) 30.dp else 86.dp))
            Column(Modifier.widthIn(max = 790.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(26.dp).height(1.dp).background(Coral))
                    Spacer(Modifier.width(10.dp))
                    Text(if (startupError) "片库入口 / 检查连接" else "这一格 / 未能放映", style = RoamType.eyebrowAccent)
                }
                Spacer(Modifier.height(18.dp))
                Text(
                    state.errorTitle ?: if (startupError) "片库还没有打开。" else "这一部没能开始。",
                    style = if (wide) RoamType.screenTitle.copy(fontSize = 46.sp, lineHeight = 56.sp) else RoamType.errorTitle,
                )
                Spacer(Modifier.height(18.dp))
                Text(
                    state.errorMessage?.takeIf { it.isNotBlank() } ?: if (startupError) {
                        "没有拿到片库回应。请确认手机还在家里的无线网络里。"
                    } else {
                        "这一部在手机上没能启动播放，可以先换一部再试。"
                    },
                    style = RoamType.bodyMuted,
                    maxLines = 7,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(24.dp))
                Column(
                    Modifier.widthIn(max = 560.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp))
                        .background(Panel).border(1.dp, Hairline, RoundedCornerShape(18.dp)).padding(17.dp),
                ) {
                    Text("接下来可以这样做", style = RoamType.eyebrowAccent)
                    Spacer(Modifier.height(7.dp))
                    Text(
                        if (startupError) {
                            "先确认手机仍连在家里的 Wi‑Fi。核对连接设置里的 Amane 地址与 Token、Emby 地址与账号；保存后漫游会重新登录并抽取片单。"
                        } else {
                            "点「再抽一部」会重新开始一轮随机。如果连续几部都放不出来，请在 Emby 服务端确认这部影片可原片直通；漫游不使用主机转码或 SMB 直读。"
                        },
                        style = RoamType.bodySmall.copy(color = IvoryMuted),
                    )
                }
                Spacer(Modifier.height(24.dp))
                RoamPrimaryButton(
                    text = if (startupError) "重新连接片库" else "再抽一部",
                    onClick = onRetry,
                    modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth(),
                )
                Spacer(Modifier.height(5.dp))
                RoamQuietButton(text = "连接设置", onClick = onSettings, modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth())
                Spacer(Modifier.height(15.dp))
                Text(
                    if (startupError) "漫游只读访问 Amane，不会写入播放进度、标签或配置。"
                    else "漫游只读访问 Amane；影片由 Emby 直通给手机解码，不请求主机转码，也不会写入 Amane 的观看进度。",
                    style = RoamType.caption.copy(fontSize = 11.sp),
                )
            }
            Spacer(Modifier.height(36.dp))
        }
    }
}