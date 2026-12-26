package com.roamcinema.app.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.file.Files

class CatalogStoreTest {
    private fun tempDir() = Files.createTempDirectory("roam-catalog-test-").toFile()

    private fun film(id: Int, title: String = "虚构电影 $id") = MetadataItem(
        id = id, number = "QA-$id", contentType = "movie", title = title,
        actors = listOf("演员甲", "演员乙"), tags = listOf("本地测试"),
        posterUrl = "/api/resources/poster.jpg", extrafanartUrls = JsonPrimitive("only-a-test"),
        scores = mapOf("local" to 8.5), fileCount = 1,
    )

    @Test
    fun roundTripKeepsCatalogAndLastSyncTime() {
        val dir = tempDir()
        try {
            val store = CatalogStore(dir, now = { 123456789L })
            val items = listOf(film(201, "星河练习生"), film(202))
            val written = store.save("http://192.168.6.2:18000", items)
            assertEquals(123456789L, written.syncedAtEpochMs)
            val hit = store.load("http://192.168.6.2:18000") as CatalogLoad.Hit
            assertEquals(written, hit.snapshot)
            assertEquals(items, hit.snapshot.items)
            assertEquals(listOf("catalog-v1.json"), dir.list()?.toList())
        } finally { dir.deleteRecursively() }
    }

    @Test
    fun missingOrDifferentRootIsNotServedAsHit() {
        val dir = tempDir()
        try {
            val store = CatalogStore(dir, now = { 10L })
            assertEquals(CatalogLoad.Miss(), store.load("http://192.168.6.2:18000"))
            store.save("http://192.168.6.2:18000", listOf(film(201)))
            val miss = store.load("http://192.168.6.2:18001") as CatalogLoad.Miss
            assertTrue(miss.reason!!.contains("另一个 Amane 地址"))
        } finally { dir.deleteRecursively() }
    }

    @Test
    fun unknownFutureFieldsAreIgnoredButNeverExecuted() {
        val dir = tempDir()
        try {
            dir.mkdirs()
            val json = Json.parseToJsonElement("""{"schemaVersion":1,"amaneBaseUrl":"http://unit.test:18000","syncedAtEpochMs":5,"futureField":{"activate":"no"},"items":[{"id":9,"title":"虚构影片","future_note":"local"}]}""")
            File(dir, "catalog-v1.json").writeText(json.toString())
            val hit = CatalogStore(dir, { 99L }).load("http://unit.test:18000") as CatalogLoad.Hit
            assertEquals(listOf(9), hit.snapshot.items.map { it.id })
            assertEquals(5L, hit.snapshot.syncedAtEpochMs)
        } finally { dir.deleteRecursively() }
    }

    @Test
    fun corruptOrIncompleteCacheFallsBackWithReason() {
        val cases = listOf(
            "{" to "损坏",
            """{"schemaVersion":2,"amaneBaseUrl":"http://unit.test:18000","syncedAtEpochMs":5,"items":[{"id":9}]}""" to "版本不受支持",
            """{"schemaVersion":1,"amaneBaseUrl":"http://unit.test:18000","syncedAtEpochMs":5,"items":[]}""" to "唯一的影片条目",
            """{"schemaVersion":1,"amaneBaseUrl":"http://unit.test:18000","syncedAtEpochMs":5,"items":[{"id":0}]}""" to "唯一的影片条目",
            """{"schemaVersion":1,"amaneBaseUrl":"http://unit.test:18000","syncedAtEpochMs":5,"items":[{"id":9},{"id":9}]}""" to "唯一的影片条目",
        )
        for ((json, note) in cases) {
            val dir = tempDir()
            try {
                File(dir, "catalog-v1.json").writeText(json)
                val miss = CatalogStore(dir).load("http://unit.test:18000") as CatalogLoad.Miss
                assertTrue(note + " / " + miss.reason, miss.reason!!.contains(note))
            } finally { dir.deleteRecursively() }
        }
    }

    @Test
    fun rejectedCatalogNeverOverwritesExistingSnapshot() {
        val dir = tempDir()
        try {
            val store = CatalogStore(dir, now = { 10L })
            store.save("http://unit.test:18000", listOf(film(1)))
            val before = File(dir, "catalog-v1.json").readText()
            for (bad in listOf(emptyList(), listOf(film(0)), listOf(film(2), film(2)), listOf(film(-1)))) {
                var rejected = false
                try { store.save("http://unit.test:18000", bad) } catch (_: IllegalArgumentException) { rejected = true }
                assertTrue(rejected)
                assertEquals(before, File(dir, "catalog-v1.json").readText())
            }
            assertEquals(listOf("catalog-v1.json"), dir.list()?.toList())
        } finally { dir.deleteRecursively() }
    }

    @Test
    fun failedAtomicReplacePreservesOldSnapshotAndCleansTemp() {
        val dir = tempDir()
        val first = CatalogStore(dir, now = { 10L })
        first.save("http://unit.test:18000", listOf(film(1)))
        val before = File(dir, "catalog-v1.json").readText()
        val failing = CatalogStore(dir, { 20L }, replaceFile = { _, _ -> throw IOException("simulated swap failure") })
        var failed = false
        try { failing.save("http://unit.test:18000", listOf(film(2))) } catch (e: IOException) {
            assertTrue(e.message!!.contains("simulated swap failure")); failed = true
        }
        assertTrue(failed)
        assertEquals(before, File(dir, "catalog-v1.json").readText())
        assertEquals(listOf("catalog-v1.json"), dir.list()?.toList())
        val hit = first.load("http://unit.test:18000") as CatalogLoad.Hit
        assertEquals(listOf(1), hit.snapshot.items.map { it.id })
        assertFalse(hit.snapshot.items.any { it.title == film(2).title })
    }

    @Test
    fun permanentDirectoryFailureLeavesNoTempAndReportsError() {
        val dir = tempDir()
        try {
            val blocked = File(dir, "catalog")
            blocked.writeText("not a directory")
            var failed = false
            try { CatalogStore(blocked).save("http://unit.test:18000", listOf(film(1))) } catch (e: IOException) { failed = true }
            assertTrue(failed)
            assertTrue(blocked.isFile)
            assertEquals("not a directory", blocked.readText())
            assertEquals(CatalogLoad.Miss(), CatalogStore(blocked).load("http://unit.test:18000"))
        } finally { dir.deleteRecursively() }
    }
}
