package com.roamcinema.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.roamcinema.app.data.ConnectionSettings
import com.roamcinema.app.domain.AppPhase
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 初次设置与后续改连接共用。账号只在此表单中短暂停留，保存后交给本机 Keystore 加密。 */
@Composable
internal fun SettingsScreen(
    state: RoamUiState,
    onSave: (ConnectionSettings) -> Unit,
    onCancel: () -> Unit,
    onRefreshCatalog: () -> Unit,
) {
    val canCancel = state.settingsOpen && state.phase != AppPhase.SETUP
    val busy = state.settingsSaving
    val initial = remember { state.settings ?: ConnectionSettings() }
    var amaneBase by remember { mutableStateOf(initial.amaneBaseUrl) }
    var amaneToken by remember { mutableStateOf(initial.amaneToken) }
    var embyBase by remember { mutableStateOf(initial.embyBaseUrl) }
    var embyUsername by remember { mutableStateOf(initial.embyUsername) }
    var embyPassword by remember { mutableStateOf(initial.embyPassword) }
    var showToken by remember { mutableStateOf(false) }
    var showPassword by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val submit: () -> Unit = {
        focus.clearFocus()
        onSave(
            ConnectionSettings(
                amaneBaseUrl = amaneBase, amaneToken = amaneToken,
                embyBaseUrl = embyBase, embyUsername = embyUsername, embyPassword = embyPassword,
            ),
        )
    }
    BackHandler(enabled = canCancel && !busy) { onCancel() }

    BoxWithConstraintsRoot { wide, maxHeight ->
        Column(
            modifier = Modifier.fillMaxSize().imePadding().statusBarsPadding().navigationBarsPadding(),
        ) {
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 30.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    modifier = Modifier.widthIn(max = 780.dp).fillMaxWidth()
                        .padding(horizontal = if (wide) 34.dp else 21.dp, vertical = 12.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        if (canCancel) {
                            RoamQuietButton(
                                text = "返回",
                                onClick = onCancel,
                                icon = Icons.Outlined.ArrowBack,
                                enabled = !busy,
                            )
                        } else {
                            BrandLockup()
                        }
                        Spacer(Modifier.weight(1f))
                        RoamBadge("Amane 只读", dotColor = Sage)
                    }
                    Spacer(Modifier.height(26.dp))
                    Text("YOUR LIBRARY / 片库入口", style = RoamType.eyebrowAccent)
                    Spacer(Modifier.height(12.dp))
                    Text(
                        if (canCancel) "调整片库连接" else "连接你的片库",
                        style = if (wide) RoamType.screenTitle.copy(fontSize = 46.sp, lineHeight = 54.sp) else RoamType.screenTitle,
                    )
                    Spacer(Modifier.height(13.dp))
                    Text(
                        if (canCancel) "改完保存后会重新登录，并随机抽取一部新影片。当前播放位置不会写回 Amane 或 Emby。"
                        else "漫游从 Amane 取片单、海报和简介，再从 Emby 直接取原片，把解码交给手机。这里填写的连接只留在这台手机。",
                        style = RoamType.bodyMuted,
                    )
                    Spacer(Modifier.height(19.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color(0xFF14130F))
                            .border(1.dp, Hairline, RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Box(Modifier.padding(top = 6.dp).size(6.dp).clip(CircleShape).background(Sage))
                        Spacer(Modifier.width(10.dp))
                        Text(
                            "Amane 只读：只用 GET 查询片单与元数据，不修改它的内容、标签、收藏或已看记录。播放偏好只存在本机。",
                            style = RoamType.bodySmall.copy(fontSize = 12.sp, lineHeight = 19.sp),
                        )
                    }
                    Spacer(Modifier.height(24.dp))

                    SettingsSection(number = "01", title = "Amane · 片单与资料", subtitle = "只读元数据，本地随机抽取") {
                        RoamField(
                            value = amaneBase, onValueChange = { amaneBase = it }, label = "Amane 根地址",
                            placeholder = "http://192.0.2.2:18000", keyboardType = KeyboardType.Uri,
                            enabled = !busy, onNext = { focus.moveFocus(FocusDirection.Down) },
                            supporting = "只填协议、主机与端口，不要带 /api 或查询参数。",
                        )
                        Spacer(Modifier.height(11.dp))
                        RoamField(
                            value = amaneToken, onValueChange = { amaneToken = it }, label = "Amane API Token",
                            placeholder = "粘贴 Amane 的 API Token", password = true, revealed = showToken,
                            onToggleReveal = { showToken = !showToken }, keyboardType = KeyboardType.Password,
                            enabled = !busy, onNext = { focus.moveFocus(FocusDirection.Down) },
                            supporting = "在 Amane 桌面端复制；只通过 Authorization 请求头发送，不放进网址。",
                        )
                    }
                    Spacer(Modifier.height(15.dp))
                    SettingsSection(number = "02", title = "Emby · 直接播片", subtitle = "原片直通给手机，由 MediaCodec 解码") {
                        RoamField(
                            value = embyBase, onValueChange = { embyBase = it }, label = "Emby 地址",
                            placeholder = "http://192.0.2.2:8096", keyboardType = KeyboardType.Uri,
                            enabled = !busy, onNext = { focus.moveFocus(FocusDirection.Down) },
                            supporting = "填根地址或粘贴 /web 首页地址均可，保存后统一到 /emby。手机不要填 localhost。",
                        )
                        Spacer(Modifier.height(11.dp))
                        RoamField(
                            value = embyUsername, onValueChange = { embyUsername = it }, label = "Emby 用户名",
                            placeholder = "你的 Emby 账号", enabled = !busy,
                            onNext = { focus.moveFocus(FocusDirection.Down) },
                        )
                        Spacer(Modifier.height(11.dp))
                        RoamField(
                            value = embyPassword, onValueChange = { embyPassword = it }, label = "Emby 密码",
                            placeholder = "只保存在这台手机", password = true, revealed = showPassword,
                            onToggleReveal = { showPassword = !showPassword }, keyboardType = KeyboardType.Password,
                            enabled = !busy, onNext = { focus.clearFocus() }, onDone = submit, imeAction = ImeAction.Done,
                            supporting = "用于向 Emby 登录并请求原片直通。漫游不启用转码，也不扫描或改写 SMB 共享。",
                        )
                    }
                    if (canCancel) {
                        val syncedLabel = remember(state.catalogSyncedAtMs) {
                            state.catalogSyncedAtMs?.let { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA).format(Date(it)) }
                        }
                        Spacer(Modifier.height(15.dp))
                        SettingsSection(number = "03", title = "本机片库快照", subtitle = "下次打开直接读本机，需要时再手动更新") {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                                Box(Modifier.padding(top = 6.dp).size(7.dp).clip(CircleShape).background(if (state.catalogSyncedAtMs != null) Sage else IvoryFaint))
                                Spacer(Modifier.width(11.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        when {
                                            state.catalogSyncedAtMs == null -> "尚未保存本机快照"
                                            state.catalogFromCache -> "正在使用本机快照 · ${state.catalogCount} 部"
                                            else -> "本机快照已就绪 · ${state.catalogCount} 部"
                                        },
                                        style = RoamType.body.copy(color = Ivory),
                                    )
                                    Spacer(Modifier.height(3.dp))
                                    Text(
                                        if (syncedLabel != null) "上次同步：$syncedLabel" else "首次完整读取成功后会保存到本机。",
                                        style = RoamType.caption,
                                    )
                                }
                            }
                            Spacer(Modifier.height(13.dp))
                            RefreshCatalogButton(refreshing = state.catalogRefreshing, enabled = !busy && !state.catalogRefreshing, onClick = onRefreshCatalog)
                            if (state.catalogRefreshing) {
                                Spacer(Modifier.height(10.dp))
                                val total = state.catalogRefreshTotal
                                val progress = if (total != null && total > 0) state.catalogRefreshLoaded.toFloat() / total else null
                                if (progress != null) {
                                    Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(100.dp)).background(Color(0xFF302A22))) {
                                        Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(4.dp).clip(RoundedCornerShape(100.dp)).background(CoralSoft))
                                    }
                                    Spacer(Modifier.height(7.dp))
                                }
                                Text(
                                    when {
                                        total != null && total > 0 -> "正在读取 Amane · ${state.catalogRefreshLoaded} / $total"
                                        state.catalogRefreshLoaded > 0 -> "正在读取 Amane · 已翻阅 ${state.catalogRefreshLoaded} 部"
                                        else -> "正在连接 Amane，读取完整片单与资料…"
                                    },
                                    style = RoamType.caption.copy(color = IvoryMuted),
                                )
                            }
                            if (state.catalogRefreshError != null) {
                                Spacer(Modifier.height(10.dp))
                                Text(state.catalogRefreshError, style = RoamType.bodySmall.copy(color = Danger), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                            }
                            if (state.catalogRefreshMessage != null) {
                                Spacer(Modifier.height(10.dp))
                                Text(state.catalogRefreshMessage, style = RoamType.bodySmall.copy(color = Sage), modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                            }
                            Spacer(Modifier.height(11.dp))
                            Text(
                                "刷新按上面已保存的连接读取 Amane 的全部影片资料。成功后更新本机快照，并重新洗牌后续片单；当前播放与回看足迹保留，不会打断。失败则原片库照常使用。",
                                style = RoamType.caption.copy(lineHeight = 18.sp),
                            )
                        }
                    }
                    Spacer(Modifier.height(19.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) {
                        InfoNote("凭据保护", "Amane Token 与 Emby 账号密码经 Android Keystore 加密后只留在这台手机；不写日志、不进项目文件。", Modifier.weight(1f))
                        if (wide) {
                            InfoNote("取流方式", "Emby 按自己的逻辑定位原片，经 HTTP 直通给手机 MediaCodec 解码；不请求转码，不直读 SMB，不为下一部预热磁盘。", Modifier.weight(1f))
                        }
                    }
                    Spacer(Modifier.height(22.dp))
                    if (state.settingsError != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp))
                                .background(Color(0xFF301913)).border(1.dp, Coral.copy(alpha = 0.45f), RoundedCornerShape(15.dp))
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Icon(Icons.Outlined.ErrorOutline, contentDescription = null, tint = Danger, modifier = Modifier.padding(top = 1.dp).size(18.dp))
                            Spacer(Modifier.width(9.dp))
                            Text(state.settingsError, style = RoamType.bodySmall.copy(color = Danger), modifier = Modifier.weight(1f))
                        }
                        Spacer(Modifier.height(12.dp))
                    }
                    RoamPrimaryButton(
                        text = if (state.phase == AppPhase.SETUP) "保存并开始漫游" else "保存并重新抽取",
                        onClick = submit,
                        enabled = !busy, loading = busy,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (canCancel) {
                        Spacer(Modifier.height(5.dp))
                        RoamQuietButton(
                            text = if (state.phase == AppPhase.READY) "先不改，返回播放" else "先不改，返回",
                            onClick = onCancel, enabled = !busy, modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "游戏规则很简单：打开就随机放，中间上滑换片，左侧上下滑亮度，右侧上下滑音量。",
                        style = RoamType.caption,
                    )
                }
            }
        }
    }
}

@Composable
private fun RefreshCatalogButton(refreshing: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(100.dp)
    val active = enabled || refreshing
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(shape)
            .background(if (active) Color(0xFF251E18) else Color(0xFF1A1713))
            .border(1.dp, if (active) Coral.copy(alpha = 0.65f) else Hairline, shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (refreshing) {
            RoamSpinner(modifier = Modifier.size(18.dp), size = 18.dp, color = CoralSoft)
        } else {
            Icon(Icons.Outlined.Refresh, contentDescription = null, tint = if (active) CoralSoft else IvoryFaint, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(8.dp))
        Text("刷新片库", style = RoamType.button.copy(color = if (active) CoralSoft else IvoryFaint))
    }
}

@Composable
private fun BoxWithConstraintsRoot(content: @Composable (wide: Boolean, maxHeight: androidx.compose.ui.unit.Dp) -> Unit) {
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize().background(Ink)) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val glow = Offset(w * 0.95f, 0f)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Coral.copy(alpha = 0.18f), Coral.copy(alpha = 0.04f), Color.Transparent),
                    center = glow, radius = w * 0.82f,
                ),
                center = glow, radius = w * 0.82f,
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Gold.copy(alpha = 0.07f), Color.Transparent),
                    center = Offset(w * 0.0f, h * 0.95f), radius = w * 0.8f,
                ),
                center = Offset(w * 0.0f, h * 0.95f), radius = w * 0.8f,
            )
            drawLine(Color(0x17F2EBDD), Offset(w * 0.065f, 0f), Offset(w * 0.065f, h), 1.dp.toPx())
        }
        content(maxWidth >= 600.dp, maxHeight)
    }
}

@Composable
private fun SettingsSection(
    number: String,
    title: String,
    subtitle: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Panel)
            .border(1.dp, Hairline, RoundedCornerShape(22.dp)).padding(horizontal = 17.dp, vertical = 17.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(number, style = RoamType.number.copy(fontSize = 23.sp, color = CoralSoft))
            Spacer(Modifier.width(11.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = RoamType.sectionLabel.copy(fontSize = 16.sp, lineHeight = 22.sp))
                Spacer(Modifier.height(2.dp))
                Text(subtitle, style = RoamType.caption.copy(fontSize = 11.sp))
            }
        }
        Spacer(Modifier.height(16.dp))
        content()
    }
}

@Composable
private fun InfoNote(title: String, text: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(title, style = RoamType.eyebrow)
        Spacer(Modifier.height(5.dp))
        Text(text, style = RoamType.caption.copy(fontSize = 11.sp, lineHeight = 18.sp, color = IvoryFaint))
    }
}

@Composable
private fun RoamField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    password: Boolean = false,
    revealed: Boolean = false,
    onToggleReveal: (() -> Unit)? = null,
    supporting: String? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Next,
    enabled: Boolean = true,
    onNext: (() -> Unit)? = null,
    onDone: (() -> Unit)? = null,
) {
    val focus = LocalFocusManager.current
    val shape = RoundedCornerShape(12.dp)
    val transform: VisualTransformation = if (password && !revealed) PasswordVisualTransformation() else VisualTransformation.None
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        enabled = enabled,
        singleLine = true,
        shape = shape,
        textStyle = RoamType.field.copy(color = if (enabled) Ivory else IvoryMuted),
        label = { Text(label, style = RoamType.fieldLabel) },
        placeholder = placeholder?.let { hint -> { Text(hint, style = RoamType.field.copy(color = IvoryFaint)) } },
        supportingText = supporting?.let { note -> { Text(note, style = RoamType.caption.copy(lineHeight = 17.sp)) } },
        visualTransformation = transform,
        trailingIcon = if (onToggleReveal != null) {
            {
                IconButton(onClick = onToggleReveal, enabled = enabled, modifier = Modifier.size(40.dp)) {
                    Icon(
                        if (revealed) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                        contentDescription = if (revealed) "隐藏$label" else "显示$label",
                        tint = IvoryMuted, modifier = Modifier.size(19.dp),
                    )
                }
            }
        } else null,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction),
        keyboardActions = KeyboardActions(
            onNext = { onNext?.invoke() },
            onDone = { onDone?.invoke() ?: focus.clearFocus() },
        ),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = Ivory,
            unfocusedTextColor = Ivory,
            disabledTextColor = IvoryMuted,
            focusedContainerColor = PanelHigh,
            unfocusedContainerColor = Color.Transparent,
            disabledContainerColor = Color.Transparent,
            cursorColor = Coral,
            focusedBorderColor = Coral.copy(alpha = 0.9f),
            unfocusedBorderColor = HairlineStrong,
            disabledBorderColor = Hairline,
            focusedLabelColor = CoralSoft,
            unfocusedLabelColor = IvoryMuted,
            disabledLabelColor = IvoryFaint,
            focusedPlaceholderColor = IvoryFaint,
            unfocusedPlaceholderColor = IvoryFaint,
            focusedSupportingTextColor = IvoryFaint,
            unfocusedSupportingTextColor = IvoryFaint,
            disabledSupportingTextColor = IvoryFaint,
        ),
    )
}