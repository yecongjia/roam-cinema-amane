package com.roamcinema.app.ui

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.roamcinema.app.RoamViewModel
import com.roamcinema.app.data.AssetUrls
import com.roamcinema.app.data.ConnectionSettings
import com.roamcinema.app.data.MovieMapper
import com.roamcinema.app.domain.MovieSearchHit
import com.roamcinema.app.domain.MovieSearchField

/**
 * 只查询 ViewModel 已经建好的本机 Amane 片单索引；输入、清空与筛词都不会发出网络请求。
 * 只有点选一条结果，才由 ViewModel 去取这部片的详情与 Emby 直通地址。
 * 外屏一列；展开横屏后同一条目可以两列排列。打开搜索时原片暂停但保留位置。
 */
@Composable
internal fun SearchScreen(state: RoamUiState, vm: RoamViewModel, modifier: Modifier = Modifier) {
    val settings = state.settings ?: return
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    BackHandler { vm.closeSearch() }
    // 从播放页主动进入搜索，光标直接落在输入框；提交或点选后收起键盘，方便读片单。
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    Box(modifier.fillMaxSize().background(Ink)) {
        Box(
            Modifier.fillMaxWidth().height(420.dp).align(Alignment.TopCenter)
        ) {
            Box(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(listOf(Color(0x1EFF6440), Color(0x08080807), Color.Transparent))
                )
            )
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 380.dp),
            modifier = Modifier.fillMaxSize().imePadding().statusBarsPadding().navigationBarsPadding(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 0.dp, bottom = 30.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                SearchMasthead(
                    state = state,
                    focusRequester = focusRequester,
                    onQueryChange = vm::setSearchQuery,
                    onSearch = { focusManager.clearFocus() },
                    onClose = vm::closeSearch,
                )
            }
            state.searchError?.let { message ->
                item(span = { GridItemSpan(maxLineSpan) }) { SearchErrorBanner(message) }
            }
            when {
                state.searchQuery.isBlank() -> item(span = { GridItemSpan(maxLineSpan) }) { SearchStartGuide() }
                state.searchPending -> item(span = { GridItemSpan(maxLineSpan) }) {
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 24.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RoamSpinner(size = 24.dp, color = CoralSoft)
                        Spacer(Modifier.width(12.dp))
                        Text("正在本机翻阅片库…", style = RoamType.bodyMuted)
                    }
                }
                state.searchResults.isEmpty() -> item(span = { GridItemSpan(maxLineSpan) }) {
                    SearchNoResults(state.searchQuery)
                }
                else -> {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        SearchResultCount(state.searchTotal, state.searchResults.size)
                    }
                    itemsIndexed(
                        items = state.searchResults,
                        key = { _, hit -> hit.item.id },
                    ) { _, hit ->
                        val picking = state.searchPickId == hit.item.id
                        SearchResultCard(
                            hit = hit,
                            settings = settings,
                            picking = picking,
                            enabled = state.searchPickId == null,
                            onClick = {
                                focusManager.clearFocus()
                                vm.pickSearchResult(hit.item)
                            },
                        )
                    }
                    item(span = { GridItemSpan(maxLineSpan) }) { SearchFinePrint() }
                }
            }
        }
    }
}

@Composable
private fun SearchMasthead(
    state: RoamUiState,
    focusRequester: FocusRequester,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onClose: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BrandLockup()
            Spacer(Modifier.weight(1f))
            RoamBadge("本机匹配", dotColor = Sage)
            Spacer(Modifier.width(10.dp))
            IconButton(
                onClick = onClose,
                modifier = Modifier.size(44.dp).clip(CircleShape).background(Panel)
                    .border(1.dp, Hairline, CircleShape),
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "返回放映", tint = Ivory, modifier = Modifier.size(21.dp))
            }
        }
        // 有检索词就收起引导式大标题，把高度让给边输边找的结果。
        // 阔折叠内屏横屏的可用高度本就不多，软键盘弹出时更要保证结果首屏可见。
        if (state.searchQuery.isNotBlank()) {
            Spacer(Modifier.height(14.dp))
        } else {
            Spacer(Modifier.height(22.dp))
            Text("SEARCH THE ARCHIVE  /  检索片库", style = RoamType.eyebrowAccent)
            Spacer(Modifier.height(7.dp))
            Text("找到那一部。", style = RoamType.screenTitle)
            Spacer(Modifier.height(8.dp))
            Text(
                "片名、番号、演员，甚至一句剧情关键词。边输边找，拼错一点也能匹配。",
                style = RoamType.bodyMuted.copy(lineHeight = 23.sp),
            )
            Spacer(Modifier.height(16.dp))
        }
        OutlinedTextField(
            value = state.searchQuery,
            onValueChange = onQueryChange,
            modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
            enabled = state.searchPickId == null,
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            textStyle = RoamType.field.copy(color = Ivory, fontSize = 17.sp, lineHeight = 24.sp),
            placeholder = {
                Text("输入片名、演员、番号或关键词…", style = RoamType.field.copy(color = IvoryFaint, fontSize = 17.sp))
            },
            leadingIcon = {
                Icon(Icons.Rounded.Search, contentDescription = null, tint = CoralSoft, modifier = Modifier.size(23.dp))
            },
            trailingIcon = if (state.searchQuery.isNotEmpty()) {
                {
                    IconButton(
                        onClick = { onQueryChange("") },
                        enabled = state.searchPickId == null,
                        modifier = Modifier.size(44.dp),
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "清空搜索关键字", tint = IvoryMuted, modifier = Modifier.size(19.dp))
                    }
                }
            } else null,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearch() }),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = Ivory,
                unfocusedTextColor = Ivory,
                disabledTextColor = IvoryMuted,
                focusedContainerColor = PanelHigh,
                unfocusedContainerColor = Panel,
                disabledContainerColor = Panel,
                cursorColor = Coral,
                focusedBorderColor = Coral.copy(alpha = 0.9f),
                unfocusedBorderColor = HairlineStrong,
                disabledBorderColor = Hairline,
                focusedLeadingIconColor = CoralSoft,
                unfocusedLeadingIconColor = CoralSoft,
                focusedTrailingIconColor = IvoryMuted,
                unfocusedTrailingIconColor = IvoryMuted,
                focusedPlaceholderColor = IvoryFaint,
                unfocusedPlaceholderColor = IvoryFaint,
            ),
        )
        Spacer(Modifier.height(10.dp))
        Text("边输边找 · 匹配只用已载入本机的 Amane 片单资料", style = RoamType.caption)
    }
}

@Composable
private fun SearchStartGuide() {
    val shape = RoundedCornerShape(18.dp)
    Column(
        Modifier.fillMaxWidth().padding(top = 4.dp).clip(shape).background(Color(0x99171511))
            .border(1.dp, Hairline, shape).padding(horizontal = 18.dp, vertical = 17.dp)
    ) {
        Text("找片提示  /  HOW TO SEARCH", style = RoamType.eyebrowAccent)
        Spacer(Modifier.height(12.dp))
        SearchHintRow("片名与番号", "记得完整标题或番号就直接输入；记得其中一段也可以。")
        Spacer(Modifier.height(10.dp))
        SearchHintRow("演员与创作者", "演员、导演、系列、片商、发行与标签都参与匹配。")
        Spacer(Modifier.height(10.dp))
        SearchHintRow("多个关键词", "用空格分开，例如演员名加年份；剧情简介里的词也能搜。")
    }
}

@Composable
private fun SearchHintRow(title: String, text: String) {
    Row(Modifier.fillMaxWidth()) {
        Box(Modifier.padding(top = 7.dp).size(5.dp).clip(CircleShape).background(Coral))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = RoamType.sectionLabel)
            Text(text, style = RoamType.bodySmall.copy(lineHeight = 20.sp))
        }
    }
}

@Composable
private fun SearchNoResults(query: String) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        Modifier.fillMaxWidth().padding(top = 4.dp).clip(shape).background(Panel)
            .border(1.dp, Hairline, shape).padding(horizontal = 18.dp, vertical = 19.dp),
    ) {
        Text("NO MATCH  /  暂无匹配", style = RoamType.eyebrowAccent)
        Spacer(Modifier.height(8.dp))
        Text("片库里没有找到“${query.trim()}”。", style = RoamType.dialogTitle)
        Spacer(Modifier.height(8.dp))
        Text(
            "试试少输几个字、换一个拼法，或只用演员名、番号的一部分来搜。多个关键词会用空格分开。",
            style = RoamType.bodySmall.copy(lineHeight = 21.sp),
        )
    }
}

@Composable
private fun SearchErrorBanner(message: String) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(Color(0x26FF8569)).border(1.dp, Danger.copy(alpha = 0.5f), shape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(Icons.Outlined.ErrorOutline, contentDescription = null, tint = Danger, modifier = Modifier.padding(top = 1.dp).size(19.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text("这一部还没能开始", style = RoamType.sectionLabel.copy(color = Danger))
            Spacer(Modifier.height(3.dp))
            Text(message, style = RoamType.bodySmall.copy(color = Ivory, lineHeight = 20.sp))
        }
    }
}

@Composable
private fun SearchResultCount(total: Int, shown: Int) {
    Row(Modifier.fillMaxWidth().padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            if (total > shown) "找到 $total 部 · 先看最相关的 $shown 部" else "找到 $total 部影片",
            style = RoamType.meta.copy(color = Ivory), modifier = Modifier.weight(1f),
        )
        Text("按匹配度排序", style = RoamType.caption.copy(color = IvoryFaint))
    }
}

@Composable
private fun SearchResultCard(
    hit: MovieSearchHit,
    settings: ConnectionSettings,
    picking: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val item = hit.item
    val title = MovieMapper.displayTitle(item)
    val poster = item.posterUrls.firstNotNullOfOrNull { AssetUrls.resolve(it, settings) } ?: AssetUrls.resolve(item.posterUrl, settings)
    val meta = searchMetaLine(hit)
    val matchedLine = searchMatchedLine(hit)
    val shape = RoundedCornerShape(16.dp)
    val posterShape = RoundedCornerShape(10.dp)
    Row(
        Modifier.fillMaxWidth().alpha(if (enabled || picking) 1f else 0.48f)
            .clip(shape).background(if (picking) PanelHigh else Panel)
            .border(1.dp, if (picking) Coral.copy(alpha = 0.58f) else Hairline, shape)
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = "播放《$title》", onClick = onClick)
            .padding(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            Modifier.width(72.dp).height(104.dp).clip(posterShape).background(PanelHigh).border(1.dp, Hairline, posterShape),
            contentAlignment = Alignment.Center,
        ) {
            if (!poster.isNullOrBlank()) {
                AsyncImage(
                    model = poster, contentDescription = "《$title》海报",
                    contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
                )
            } else {
                Text("影", style = RoamType.sidebarTitle.copy(fontSize = 26.sp), color = IvoryFaint)
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                RoamBadge("匹配 · ${hit.primaryField.label}", dotColor = if (picking) CoralSoft else Gold)
                Spacer(Modifier.weight(1f))
                if (picking) {
                    RoamSpinner(size = 20.dp, color = CoralSoft)
                } else {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = IvoryFaint, modifier = Modifier.size(20.dp))
                }
            }
            Spacer(Modifier.height(7.dp))
            Text(
                title, style = RoamType.dialogTitle.copy(fontSize = 21.sp, lineHeight = 28.sp),
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            if (meta.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(meta, style = RoamType.meta, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (matchedLine != null) {
                Spacer(Modifier.height(5.dp))
                Text(
                    matchedLine,
                    style = RoamType.bodySmall.copy(color = Color(0xD9F2EBDD), lineHeight = 19.sp),
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
            if (picking) {
                Spacer(Modifier.height(5.dp))
                Text("正在准备这一部…", style = RoamType.caption.copy(color = CoralSoft))
            }
        }
    }
}

private fun searchMetaLine(hit: MovieSearchHit): String {
    val item = hit.item
    val title = MovieMapper.displayTitle(item)
    return listOfNotNull(
        item.number.trim().takeIf { it.isNotEmpty() && it != title },
        item.release?.trim()?.takeIf { it.isNotEmpty() },
        item.runtime?.let(::formatRuntime),
        item.studio?.trim()?.takeIf { it.isNotEmpty() },
    ).joinToString(" · ")
}

private fun searchMatchedLine(hit: MovieSearchHit): String? {
    if (hit.primaryField == MovieSearchField.TITLE || hit.primaryField == MovieSearchField.NUMBER) return null
    val text = hit.matchedText?.trim().orEmpty()
    if (text.isEmpty()) return null
    return "${hit.primaryField.label} · $text"
}

@Composable
private fun SearchFinePrint() {
    Text(
        "搜索只在本机匹配，不会把关键词发给服务器。点选后才向 Amane 取这一部的详情、向 Emby 请求直通；不会预取、预热或转码。",
        style = RoamType.caption.copy(color = IvoryFaint, lineHeight = 18.sp),
        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
    )
}
