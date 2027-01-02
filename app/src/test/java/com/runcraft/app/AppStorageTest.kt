package com.runcraft.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AppStorageTest {
    @get:Rule val temp = TemporaryFolder()
    private val files by lazy { temp.newFolder("files") }
    private val cache by lazy { temp.newFolder("cache") }
    private val external by lazy { temp.newFolder("external") }
    private val storage by lazy { AppStorage(files, cache, external) }

    @Test fun newInstallUsesReclaimableMapStorage() {
        assertEquals(cache.resolve("amap2d"), storage.mapDirectory())
        assertEquals(cache.resolve("amap2d"), AppStorage(files, cache, null).mapDirectory())
        assertEquals(AppStorage.Usage(0, 0), storage.measure())
    }

    @Test fun upgradeIsolatesLegacyMapDirectoryWithoutCopying() {
        val map = external.resolve("amap").apply { mkdirs() }
        assertEquals(cache.resolve("amap2d"), storage.mapDirectory())
        assertTrue(map.isDirectory)
        assertFalse(storage.mapDirectory().exists())
    }

    @Test fun measurementUsesOnlyNamedFilesAndMapTrees() {
        cache.resolve("amap/data_v6").apply { mkdirs() }.resolve("tiles").writeBytes(ByteArray(80))
        external.resolve("amap/VM3DRes").apply { mkdirs() }.resolve("engine").writeBytes(ByteArray(20))
        storage.mapDirectory().resolve("Amap/tiles").apply { mkdirs() }.resolve("tile").writeBytes(ByteArray(44))
        // 旧版本遗留的学校目录不再读写，也不再计入存储空间统计
        files.resolve("schools.json").writeBytes(ByteArray(13))
        cache.resolve("schools.json.gz").writeBytes(ByteArray(7))
        files.resolve("rc_payload.json").writeBytes(ByteArray(11))
        files.resolve("update").apply { mkdirs() }.resolve("app-release.apk.idsig").writeBytes(ByteArray(5))
        val other = files.resolve("other").apply { writeBytes(ByteArray(4096)) }
        assertEquals(AppStorage.Usage(44, 16, 100), storage.measure())
        storage.clearMapCache()
        storage.clearMapCache()
        assertEquals(AppStorage.Usage(0, 16, 0), storage.measure())
        assertEquals(13L, files.resolve("schools.json").length())
        assertEquals(7L, cache.resolve("schools.json.gz").length())
        assertEquals(4096L, other.length())
    }

    @Test fun cleanupNeverUsesFilesDirAndPreservesUnknownLegacyData() {
        val saved = files.resolve("route").apply { writeText("keep") }
        val unrelated = cache.resolve("amap").apply { mkdirs() }.resolve("other").apply { writeText("other") }
        val noExternal = AppStorage(files, cache, null)
        noExternal.mapDirectory().apply { mkdirs() }.resolve("tile").writeText("cache")
        noExternal.clearMapCache()
        assertFalse(noExternal.mapDirectory().exists())
        assertEquals("keep", saved.readText())
        assertEquals("other", unrelated.readText())
    }
}
