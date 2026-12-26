package com.roamcinema.app.domain

import com.roamcinema.app.data.MetadataItem
import com.roamcinema.app.data.MovieUi

/** 演员随机队列的候选只来自已取回的 Amane 元数据；不新增网络请求，也不按其他字段猜测。 */
object ActorCatalog {
    fun filmsWithActor(items: List<MetadataItem>, rawName: String): List<MetadataItem> {
        val name = rawName.trim()
        if (name.isEmpty()) return emptyList()
        return items.filter { item -> item.actors.any { it.trim() == name } }
    }

    fun hasActor(movie: MovieUi?, rawName: String): Boolean {
        val name = rawName.trim()
        return name.isNotEmpty() && movie?.actors?.any { it.name.trim() == name } == true
    }
}
