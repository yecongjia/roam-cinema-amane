package com.roamcinema.app.domain

import kotlin.random.Random

/**
 * 等概率无放回抽签：一轮里每部影片恰好出现一次，抽完重新洗牌。
 * 新一轮的第一部会避开上一轮最后一部（片库 >= 2 时），所以连续两次上滑绝不会紧挨着同一部。
 */
class RandomBag<T>(private val random: Random = Random.Default) {
    private val all = mutableListOf<T>()
    private val remaining = mutableListOf<T>()
    private var lastEmitted: T? = null

    val size: Int get() = all.size
    val remainingCount: Int get() = remaining.size

    fun reset(items: List<T>) {
        all.clear()
        all.addAll(items.distinct())
        remaining.clear()
        remaining.addAll(all)
        lastEmitted = null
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
        if (remaining.size == all.size && remaining.size > 1 && previous != null && remaining[index] == previous) {
            index = (index + 1) % remaining.size
        }
        val picked = remaining.removeAt(index)
        lastEmitted = picked
        return picked
    }
}
