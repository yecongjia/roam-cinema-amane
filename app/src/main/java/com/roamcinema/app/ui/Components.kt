package com.roamcinema.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.roamcinema.app.domain.RoamNotice

/** 放映机光圈似的小标记：一段珊瑚色弧线，围着一颗象牙色光点。 */
@Composable
internal fun RoamMark(modifier: Modifier = Modifier, tint: Color = Coral) {
    Canvas(modifier.size(22.dp)) {
        val stroke = 1.4.dp.toPx()
        drawCircle(color = tint.copy(alpha = 0.32f), radius = size.minDimension / 2f - stroke, style = Stroke(stroke))
        drawArc(
            color = tint, startAngle = -72f, sweepAngle = 152f, useCenter = false,
            style = Stroke(width = stroke + 0.9.dp.toPx(), cap = StrokeCap.Round),
        )
        drawCircle(color = Ivory, radius = 1.9.dp.toPx(), center = Offset(size.width * 0.72f, size.height * 0.31f))
    }
}

@Composable
internal fun BrandLockup(modifier: Modifier = Modifier) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        RoamMark()
        Spacer(Modifier.width(8.dp))
        Text("漫游", style = RoamType.sidebarTitle.copy(fontSize = 20.sp, lineHeight = 24.sp, letterSpacing = 1.2.sp))
        Spacer(Modifier.width(7.dp))
        Text("ROAM", style = RoamType.eyebrow.copy(fontSize = 9.sp, letterSpacing = 1.35.sp, color = IvoryMuted))
    }
}

@Composable
internal fun RoamSpinner(modifier: Modifier = Modifier, size: Dp = 38.dp, color: Color = Coral) {
    val transition = rememberInfiniteTransition(label = "spinner")
    val angle by transition.animateFloat(
        initialValue = 0f, targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(1450, easing = LinearEasing), RepeatMode.Restart),
        label = "spinner-angle",
    )
    Canvas(modifier.size(size).semantics { contentDescription = "正在加载" }) {
        val stroke = 2.2.dp.toPx()
        drawCircle(color = color.copy(alpha = 0.18f), style = Stroke(stroke))
        rotate(angle) {
            drawArc(
                color = color, startAngle = -90f, sweepAngle = 96f, useCenter = false,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
        }
        drawCircle(color = Ivory.copy(alpha = 0.80f), radius = 1.7.dp.toPx())
    }
}

@Composable
internal fun RoamPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    icon: ImageVector? = null,
) {
    Button(
        onClick = onClick,
        enabled = enabled && !loading,
        modifier = modifier.heightIn(min = 52.dp),
        shape = RoundedCornerShape(100.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = Coral,
            contentColor = Color(0xFF1D0B06),
            disabledContainerColor = Color(0xFF3A2A22),
            disabledContentColor = Color(0xFF9E8B7E),
        ),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
    ) {
        if (loading) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color(0xFF1D0B06), strokeWidth = 2.dp)
        } else {
            if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(text, style = RoamType.button, textAlign = TextAlign.Center)
        }
    }
}

@Composable
internal fun RoamQuietButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 46.dp),
        shape = RoundedCornerShape(100.dp),
        colors = ButtonDefaults.textButtonColors(contentColor = IvoryMuted, disabledContentColor = IvoryFaint),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(7.dp))
        }
        Text(text, style = RoamType.button)
    }
}

/** 播放控制上的小胶囊按钮；主要动作用珊瑚底，其余用半透明深底。 */
@Composable
internal fun RoamPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Boolean = false,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    val shape = RoundedCornerShape(100.dp)
    val content = if (accent) Color(0xFF1D0B06) else Ivory
    val background = when {
        !enabled -> Color(0x55191713)
        accent -> Coral
        else -> Color(0xC21B1915)
    }
    Row(
        modifier = modifier
            .heightIn(min = 36.dp)
            .clip(shape)
            .background(background)
            .then(if (accent) Modifier else Modifier.border(1.dp, HairlineStrong, shape))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(5.dp))
        }
        Text(text, style = RoamType.pill.copy(color = if (enabled) content else IvoryFaint), maxLines = 1)
    }
}

@Composable
internal fun RoamBadge(text: String, modifier: Modifier = Modifier, dotColor: Color? = null) {
    val shape = RoundedCornerShape(100.dp)
    Row(
        modifier = modifier.clip(shape).background(Color(0xB8141310)).border(1.dp, Hairline, shape)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (dotColor != null) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(dotColor))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, style = RoamType.pill.copy(color = Ivory), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun RoamTag(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.clip(RoundedCornerShape(8.dp)).background(PanelHigh).border(1.dp, Hairline, RoundedCornerShape(8.dp))
            .padding(horizontal = 9.dp, vertical = 5.dp),
    ) { Text(text, style = RoamType.tag, maxLines = 1) }
}

/** 全局提示：出现时在底部浮出一条可点按关闭的短讯，退场时保留最后一条的文字做淡出。 */
@Composable
internal fun NoticeOverlay(notice: RoamNotice?, onDismiss: (Long) -> Unit, modifier: Modifier = Modifier) {
    var last by remember { mutableStateOf<RoamNotice?>(null) }
    LaunchedEffect(notice) { if (notice != null) last = notice }
    val shown = notice ?: last
    AnimatedVisibility(
        visible = notice != null,
        enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 2 },
        exit = fadeOut(tween(150)),
        modifier = modifier,
    ) {
        val item = shown ?: return@AnimatedVisibility
        val shape = RoundedCornerShape(18.dp)
        Row(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .clip(shape)
                .background(Color(0xF21B1915))
                .border(1.dp, HairlineStrong, shape)
                .clickable(onClickLabel = "关闭提示") { onDismiss(item.id) }
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(Coral))
            Spacer(Modifier.width(10.dp))
            Text(item.message, style = RoamType.bodySmall.copy(color = Ivory, lineHeight = 19.sp), modifier = Modifier.weight(1f))
        }
    }
}
