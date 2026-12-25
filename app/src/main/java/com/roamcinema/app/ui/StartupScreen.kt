package com.roamcinema.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 冷启动：先让片库被读完，再让手机决定开场。背景的同心圆像暗室里的光圈刻度。 */
@Composable
internal fun StartupScreen(state: RoamUiState) {
    BoxWithConstraints(Modifier.fillMaxSize().background(Ink)) {
        val wide = maxWidth >= 600.dp
        val shortHeight = maxHeight < 510.dp
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val topGlow = Offset(w * 0.94f, h * 0.04f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Coral.copy(alpha = 0.30f), Coral.copy(alpha = 0.08f), Color.Transparent),
                    center = topGlow, radius = w * 0.96f,
                ),
                center = topGlow, radius = w * 0.96f,
            )
            val lowGlow = Offset(w * 0.02f, h * 0.94f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Gold.copy(alpha = 0.12f), Color.Transparent),
                    center = lowGlow, radius = w * 0.80f,
                ),
                center = lowGlow, radius = w * 0.80f,
            )
            val focus = Offset(w * 0.97f, h * 0.36f)
            for (i in 0..3) {
                drawCircle(
                    color = Ivory.copy(alpha = 0.055f), center = focus,
                    radius = w * (0.26f + i * 0.115f), style = Stroke(width = 1.dp.toPx()),
                )
            }
            drawLine(Color(0x18F2EBDD), Offset(w * 0.065f, 0f), Offset(w * 0.065f, h), 1.dp.toPx())
            drawLine(Color(0x14F2EBDD), Offset(w * 0.935f, 0f), Offset(w * 0.935f, h), 1.dp.toPx())
            for (i in 0..7) {
                val x = w * 0.86f + i * w * 0.012f
                drawLine(Color(0x28F2EBDD), Offset(x, h * 0.91f), Offset(x, h * 0.91f + (if (i % 2 == 0) 9.dp.toPx() else 5.dp.toPx())), 1.dp.toPx())
            }
        }

        Column(
            modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
                .padding(horizontal = if (wide) 52.dp else 28.dp, vertical = if (shortHeight) 12.dp else 20.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                BrandLockup()
                Spacer(Modifier.weight(1f))
                Text("只读片库", style = RoamType.eyebrow.copy(letterSpacing = 1.4.sp))
            }
            Spacer(Modifier.weight(1f))
            Column(Modifier.widthIn(max = 760.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(26.dp).height(1.dp).background(Coral))
                    Spacer(Modifier.width(10.dp))
                    Text("私人放映室 / 随机场", style = RoamType.eyebrowAccent)
                }
                Spacer(Modifier.height(if (shortHeight) 12.dp else 22.dp))
                val heroStyle = when {
                    shortHeight -> RoamType.hero.copy(fontSize = 40.sp, lineHeight = 47.sp)
                    wide -> RoamType.heroWide
                    else -> RoamType.hero
                }
                Text(if (wide) "今晚，让片库\n替你决定。" else "今晚，\n让片库\n替你决定。", style = heroStyle)
                Spacer(Modifier.height(if (shortHeight) 10.dp else 20.dp))
                Text(
                    "不猜口味，不记历史，不把看过当作负担。\n只从你的 Amane 片库里，随机走进下一部。",
                    style = RoamType.bodyMuted,
                )
            }
            Spacer(Modifier.weight(1f))
            Column(Modifier.widthIn(max = 760.dp).fillMaxWidth()) {
                val total = state.catalogTotal
                if (total != null && total > 0) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("翻阅片库", style = RoamType.eyebrow)
                        Spacer(Modifier.weight(1f))
                        Text("${state.catalogLoaded} / $total", style = RoamType.meta)
                    }
                    Spacer(Modifier.height(9.dp))
                    Box(
                        Modifier.fillMaxWidth().height(2.dp).clip(RoundedCornerShape(4.dp)).background(Color(0x24F2EBDD)),
                    ) {
                        Box(
                            Modifier.fillMaxHeight()
                                .fillMaxWidth((state.catalogLoaded.toFloat() / total.toFloat()).coerceIn(0f, 1f))
                                .background(Coral),
                        )
                    }
                    Spacer(Modifier.height(17.dp))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RoamSpinner(size = 38.dp)
                    Spacer(Modifier.width(15.dp))
                    Column(Modifier.weight(1f)) {
                        Text(state.startupMessage, style = RoamType.sectionLabel)
                        Spacer(Modifier.height(2.dp))
                        val defaultDetail = if (total != null && total > 0 && state.catalogLoaded >= total) {
                            "已翻阅 ${state.catalogLoaded} 部 · 正在抽取今晚的第一部"
                        } else {
                            "只读访问 Amane，不写入进度、标签或配置。"
                        }
                        Text(state.startupDetail ?: defaultDetail, style = RoamType.caption.copy(fontSize = 12.sp, color = IvoryMuted))
                    }
                }
                Spacer(Modifier.height(if (shortHeight) 14.dp else 24.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(Hairline))
                Spacer(Modifier.height(if (shortHeight) 8.dp else 13.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("只读接入  ·  凭据只存这台手机  ·  一轮不重样", style = RoamType.caption)
                    if (!shortHeight) Text("漫游 v1.0", style = RoamType.caption)
                }
            }
        }
    }
}
