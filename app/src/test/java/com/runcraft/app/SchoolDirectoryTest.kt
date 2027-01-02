package com.runcraft.app

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class SchoolDirectoryTest {
    // 所有测试使用 runBlocking 的单线程事件循环和内存数据源，不访问真实服务器。
    private class FakeSource(val count: Int) : SchoolSource {
        var provinceCalls = 0
        val calls = IntArray(count)
        var active = 0
        var peak = 0
        var respond: suspend (Int) -> List<Api27.School> = { i ->
            yield()
            listOf(Api27.School().apply { id = "$i"; name = "示例大学$i" })
        }

        override suspend fun provinces(): List<Province> {
            provinceCalls++
            return List(count) { Province("$it", "地区$it") }
        }

        override suspend fun schools(province: Province): List<Api27.School> {
            val index = province.id.toInt()
            calls[index]++
            active++
            peak = maxOf(peak, active)
            return try { respond(index) } finally { active-- }
        }
    }

    @Test fun concurrentAndRepeatedSearchesShareOneDirectory() = runBlocking {
        val server = FakeSource(34)
        val directory = SchoolDirectory(server)
        val replies = List(6) { async { directory.load() } }.awaitAll()
        replies.forEach { assertSame(directory.cached, it) }
        assertEquals(34, directory.load().search("大学").total)
        assertEquals(1, directory.load().search("  大学29  ").total)
        assertEquals(0, directory.load().search("中").total)
        assertEquals(1, server.provinceCalls)
        assertEquals(34, server.calls.sum())
        assertEquals(4, server.peak)
        assertEquals(List(34) { "$it" }, replies.first().schools.map { it.id })
    }

    @Test fun partialResultsRetryOnlyTheFailedRegion() = runBlocking {
        val server = FakeSource(3)
        val normal = server.respond
        server.respond = { i -> when {
            i == 0 -> emptyList()
            i == 1 && server.calls[i] == 1 -> throw IOException("temporary")
            else -> normal(i)
        } }
        val directory = SchoolDirectory(server)
        val partial = directory.load()
        assertNull(directory.cached)
        assertEquals(1, partial.missing)
        assertEquals(listOf("2"), partial.schools.map { it.id })
        val full = directory.load()
        assertEquals(0, full.missing)
        assertSame(full, directory.cached)
        assertEquals(listOf("1", "2"), full.schools.map { it.id })
        assertEquals(listOf(1, 2, 1), server.calls.toList())
        assertEquals(1, server.provinceCalls)
    }

    @Test fun cancellationReleasesWorkersAndDoesNotCacheIncompleteResults() = runBlocking {
        val server = FakeSource(12)
        val started = CompletableDeferred<Unit>()
        val normal = server.respond
        server.respond = {
            if (server.active == 4) started.complete(Unit)
            awaitCancellation()
        }
        val directory = SchoolDirectory(server)
        val job = launch { directory.load() }
        withTimeout(3_000) { started.await() }
        job.cancelAndJoin()
        assertEquals(0, server.active)
        assertEquals(4, server.calls.sum())
        assertNull(directory.cached)
        server.respond = normal
        assertEquals(12, directory.load().schools.size)
        assertEquals(1, server.provinceCalls)
    }

    @Test fun emptyDirectoryIsNotCachedForever() = runBlocking {
        val server = FakeSource(2)
        val normal = server.respond
        server.respond = { emptyList() }
        val directory = SchoolDirectory(server)
        assertTrue(runCatching { directory.load() }.exceptionOrNull() is IOException)
        assertNull(directory.cached)
        server.respond = normal
        assertEquals(2, directory.load().schools.size)
    }

    @Test fun filteringReportsTheRealCountWithoutDisplayingMoreThanEighty() {
        val snapshot = SchoolDirectory.Snapshot(List(105) { Api27.School().apply { name = "测试学校$it" } }, 0)
        val hits = snapshot.search("测试")
        assertEquals(105, hits.total)
        assertEquals(80, hits.visible.size)
        assertEquals(0, snapshot.search("不存在").visible.size)
    }
}
