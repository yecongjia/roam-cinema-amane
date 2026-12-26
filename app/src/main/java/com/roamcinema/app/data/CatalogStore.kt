package com.roamcinema.app.data

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** 本机片库快照只属于一个规范化后的 Amane 根地址；不包含 Token、Emby 账号或播放记录。 */
@Serializable
data class CatalogSnapshot(
    val schemaVersion: Int = CURRENT_SCHEMA,
    val amaneBaseUrl: String,
    val syncedAtEpochMs: Long,
    val items: List<MetadataItem>,
) {
    companion object {
        const val CURRENT_SCHEMA = 1
    }
}

sealed interface CatalogLoad {
    data class Hit(val snapshot: CatalogSnapshot) : CatalogLoad
    /** reason 仅在旧文件存在但不能使用时给出；没有快照时不提示异常。 */
    data class Miss(val reason: String? = null) : CatalogLoad
}

/**
 * 应用私有目录里的 Amane 片单。启动命中就直接使用；更新时先在同目录写完整临时文件并 fsync，
 * 再用单次同盘原子替换提交。取片或写入失败都保留旧快照，下一次启动仍可读取。
 */
class CatalogStore internal constructor(
    private val directory: File,
    private val now: () -> Long = System::currentTimeMillis,
    private val replaceFile: (File, File) -> Unit = { source, target ->
        try {
            Files.move(source.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (e: AtomicMoveNotSupportedException) {
            throw IOException("此存储位置不支持原子替换，未覆盖旧片库快照。", e)
        }
    },
) {
    constructor(context: Context) : this(File(context.filesDir, CACHE_DIRECTORY))

    private val format = Json { ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true }

    fun load(amaneBaseUrl: String): CatalogLoad {
        val file = File(directory, CACHE_FILE)
        if (!file.exists()) return CatalogLoad.Miss()
        if (!file.isFile) return CatalogLoad.Miss("本机片库快照不是普通文件。")
        val snapshot = try {
            format.decodeFromString<CatalogSnapshot>(file.readText(Charsets.UTF_8))
        } catch (e: IOException) {
            return CatalogLoad.Miss("无法读取本机片库快照：${brief(e)}")
        } catch (e: SecurityException) {
            return CatalogLoad.Miss("无法读取本机片库快照：${brief(e)}")
        } catch (e: IllegalArgumentException) {
            return CatalogLoad.Miss("本机片库快照已损坏或来自不兼容的版本：${brief(e)}")
        }
        if (snapshot.schemaVersion != CatalogSnapshot.CURRENT_SCHEMA) {
            return CatalogLoad.Miss("本机片库快照版本不受支持。")
        }
        if (snapshot.amaneBaseUrl != amaneBaseUrl) {
            return CatalogLoad.Miss("本机片库快照属于另一个 Amane 地址。")
        }
        if (snapshot.items.isEmpty() || snapshot.items.any { it.id <= 0 } || snapshot.items.map { it.id }.toSet().size != snapshot.items.size) {
            return CatalogLoad.Miss("本机片库快照没有完整、唯一的影片条目。")
        }
        return CatalogLoad.Hit(snapshot)
    }

    /** 完整片单才可写入；不修改磁盘上的旧快照，除非最终原子替换成功。 */
    fun save(amaneBaseUrl: String, items: List<MetadataItem>): CatalogSnapshot {
        require(amaneBaseUrl.isNotBlank()) { "Amane 根地址不能为空。" }
        require(items.isNotEmpty()) { "不会用空片单覆盖本机快照。" }
        require(items.all { it.id > 0 } && items.map { it.id }.toSet().size == items.size) { "片单包含无效或重复的影片编号，未写入快照。" }
        val snapshot = CatalogSnapshot(amaneBaseUrl = amaneBaseUrl, syncedAtEpochMs = now(), items = items)
        val encoded = format.encodeToString(snapshot).toByteArray(Charsets.UTF_8)
        if (!directory.isDirectory && !directory.mkdirs()) {
            throw IOException("无法创建片库缓存目录。")
        }
        val target = File(directory, CACHE_FILE)
        val temp = File.createTempFile(CACHE_PREFIX, CACHE_SUFFIX, directory)
        try {
            FileOutputStream(temp).use { output ->
                output.write(encoded)
                output.flush()
                output.fd.sync()
            }
            replaceFile(temp, target)
        } finally {
            if (temp.exists()) temp.delete()
        }
        return snapshot
    }

    private fun brief(error: Throwable): String =
        error.message?.replace(Regex("\\s+"), " ")?.trim()?.take(120)?.ifEmpty { null } ?: error.javaClass.simpleName

    private companion object {
        const val CACHE_DIRECTORY = "catalog"
        const val CACHE_FILE = "catalog-v1.json"
        const val CACHE_PREFIX = "catalog-"
        const val CACHE_SUFFIX = ".tmp"
    }
}
