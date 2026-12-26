package com.roamcinema.app.domain

import kotlin.random.Random

/**
 * 等概率无放回抽签：一轮里每部影片恰好出现一次，抽完重新洗牌。
 * 新一轮的第一部会避开上一轮最后一部（片库 >= 2 时），所以连续两次上滑绝不会紧挨着同一部。
 */
class RandomBag<T>(private val random: Random = Random.Default) {
    private val all = mutableListOf<T>()
    private val remaining = mutableListOf<T>()
    var lastEmitted: T? = null
        private set
    private var emittedBeforeLastDraw: T? = null

    val size: Int get() = all.size
    val remainingCount: Int get() = remaining.size

    fun reset(items: List<T>) {
        all.clear()
        all.addAll(items.distinct())
        remaining.clear()
        remaining.addAll(all)
        lastEmitted = null
        emittedBeforeLastDraw = null
    }

    /** 手动选中的同一对象也计入本轮已播放，避免下一轮首抽立刻重复。 */
    fun markPlayed(item: T) {
        if (item !in all) return
        remaining.remove(item)
        lastEmitted = item
    }

    fun next(): T? {
        if (remaining.isEmpty()) {
            if (all.isEmpty()) return null
            remaining.addAll(all)
        }
        var index = random.nextInt(remaining.size)
        val previous = lastEmitted
        emittedBeforeLastDraw = previous
        if (remaining.size == all.size && remaining.size > 1 && previous != null && remaining[index] == previous) {
            index = (index + 1) % remaining.size
        }
        val picked = remaining.removeAt(index)
        lastEmitted = picked
        return picked
    }

    /** 抽到但无法使用的候选不再进入任何一轮；它也不算上一位真正看过的影片。 */
    fun discard(item: T) {
        if (item !in all) return
        all.remove(item)
        remaining.remove(item)
        if (lastEmitted == item) lastEmitted = emittedBeforeLastDraw
    }
}
