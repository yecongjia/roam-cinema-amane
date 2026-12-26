package com.roamcinema.app.domain

import kotlin.math.max

data class TrailEntry<T>(val value: T, val positionMs: Long = 0L)

/**
 * 本次打开 App 的放映足迹，只存在内存里。
 * 回看不会重新洗牌：沿足迹前后移动，只有已经位于最新一部时，才由调用方再抽新片。
 * 在旧位置另选新片会截断前面的去向，但随机袋已经把走过的影片都记为已看。
 */
class PlaybackTrail<T> {
    private val entries = mutableListOf<TrailEntry<T>>()
    private var cursor = -1

    val size: Int get() = entries.size
    val currentIndex: Int get() = cursor
    val current: TrailEntry<T>? get() = entries.getOrNull(cursor)
    val canGoBack: Boolean get() = cursor > 0
    val canGoForward: Boolean get() = cursor >= 0 && cursor < entries.lastIndex

    fun reset() {
        entries.clear()
        cursor = -1
    }

    /** 记录留在当前影片上的位置；历史项再次进入时从这里继续。 */
    fun rememberPosition(positionMs: Long): Boolean {
        if (cursor !in entries.indices) return false
        entries[cursor] = entries[cursor].copy(positionMs = max(0L, positionMs))
        return true
    }

    /** 新看的一部只在真的准备好后入足迹；在旧位置新看一部会截断当时还未回看的去向。 */
    fun record(value: T) {
        if (cursor in 0 until entries.lastIndex) entries.subList(cursor + 1, entries.size).clear()
        entries += TrailEntry(value)
        cursor = entries.lastIndex
    }

    /** 留在当前影片，只放弃它之后还没回看的去向；切换播放范围时用。 */
    fun discardForward(): Boolean {
        if (cursor !in entries.indices) return false
        if (cursor < entries.lastIndex) entries.subList(cursor + 1, entries.size).clear()
        return true
    }

    /** 只更新当前项的已取流数据（例如稍后补齐的演员资料），不移动足迹。 */
    fun replaceCurrent(value: T): Boolean {
        if (cursor !in entries.indices) return false
        entries[cursor] = entries[cursor].copy(value = value)
        return true
    }

    fun previous(): TrailEntry<T>? {
        if (!canGoBack) return null
        cursor -= 1
        return entries[cursor]
    }

    fun forward(): TrailEntry<T>? {
        if (!canGoForward) return null
        cursor += 1
        return entries[cursor]
    }

    /** 当前项播不了时从足迹移除；其后若还有回看项则指向它，否则停在最后一项。 */
    fun discardCurrent(): Boolean {
        if (cursor !in entries.indices) return false
        entries.removeAt(cursor)
        if (entries.isEmpty()) cursor = -1 else if (cursor >= entries.size) cursor = entries.lastIndex
        return true
    }
}
