package com.runcraft.app

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

internal data class Province(val id: String, val name: String)

internal interface SchoolSource {
    suspend fun provinces(): List<Province>
    suspend fun schools(province: Province): List<Api27.School>
}

/** 进程内只保留目录数据，不持有页面、搜索词或账号。关闭弹窗会取消当前加载。 */
internal class SchoolDirectory(private val source: SchoolSource) {
    companion object {
        val shared = SchoolDirectory(ServerSchoolSource)
        const val MAX_RESULTS = 80
    }

    data class Snapshot(val schools: List<Api27.School>, val missing: Int) {
        fun search(keyword: String): Matches {
            val query = keyword.trim()
            if (query.length < 2) return Matches(emptyList(), 0)
            val visible = ArrayList<Api27.School>()
            var total = 0
            for (school in schools) {
                if (!school.name.contains(query, ignoreCase = true)) continue
                total++
                if (visible.size < MAX_RESULTS) visible.add(school)
            }
            return Matches(visible, total)
        }
    }

    data class Matches(val visible: List<Api27.School>, val total: Int)

    private val lock = Mutex()
    private var provinces: List<Province>? = null
    private val loaded = ConcurrentHashMap<String, List<Api27.School>>()
    @Volatile
    var cached: Snapshot? = null
        private set

    suspend fun load(): Snapshot = lock.withLock {
        cached?.let { return it }
        val regions = provinces ?: source.provinces().distinctBy { it.id }.also {
            if (it.isEmpty()) throw IOException("学校目录没有省份数据")
            provinces = it
        }
        val permits = Semaphore(4)
        coroutineScope {
            for (region in regions) {
                if (loaded.containsKey(region.id)) continue
                launch {
                    permits.withPermit {
                        currentCoroutineContext().ensureActive()
                        try {
                            loaded[region.id] = source.schools(region)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: IOException) {
                            // 缺失与成功返回空列表不同。下次只补取失败省份。
                        }
                    }
                }
            }
        }
        // 按服务器给出的省份顺序合并，不让并发完成顺序影响搜索结果。
        val snapshot = Snapshot(regions.flatMap { loaded[it.id].orEmpty() }, regions.size - loaded.size)
        if (snapshot.missing == 0) {
            if (snapshot.schools.isEmpty()) {
                provinces = null
                loaded.clear()
                throw IOException("学校目录为空")
            }
            cached = snapshot
            loaded.clear()
            provinces = null
        }
        snapshot
    }
}

private object ServerSchoolSource : SchoolSource {
    override suspend fun provinces(): List<Province> = withContext(Dispatchers.IO) {
        val data = post("province/findAllProvince", "")
        List(data.length()) { i ->
            val p = data.optJSONObject(i) ?: throw IOException("省份格式错误")
            val id = p.optString("province_id").trim()
            if (id.isEmpty() || id == "null") throw IOException("缺少省份编号")
            Province(id, p.optString("province_name"))
        }
    }

    override suspend fun schools(province: Province): List<Api27.School> = withContext(Dispatchers.IO) {
        val form = "provinceId=" + URLEncoder.encode(province.id, "UTF-8")
        val data = post("sch/listSchoolByProvinceId", form)
        List(data.length()) { i ->
            val obj = data.optJSONObject(i) ?: throw IOException("学校格式错误")
            Api27.School().apply {
                id = obj.optString("school_id")
                code = obj.optString("schoolCode")
                name = obj.optString("school_name")
                url = obj.optString("lan_url").takeUnless { it.isBlank() || it == "null" }
                    ?: obj.optString("school_url")
                openId = obj.optString("openId")
                this.province = province.name
            }
        }
    }

    // 只在 IO 调度器执行；取消时主动断开当前连接，不等读超时再停止。
    private suspend fun post(path: String, form: String): JSONArray = suspendCancellableCoroutine { task ->
        val conn = URL("https://m.boxkj.com/app/$path").openConnection() as HttpURLConnection
        task.invokeOnCancellation { Dispatchers.IO.asExecutor().execute { conn.disconnect() } }
        try {
            if (!task.isActive) return@suspendCancellableCoroutine
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.useCaches = false
            conn.connectTimeout = 15_000
            conn.readTimeout = 15_000
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            conn.setRequestProperty("User-Agent", "okhttp/4.9.0")
            conn.outputStream.use { it.write(form.toByteArray(Charsets.UTF_8)) }
            val status = conn.responseCode
            if (status !in 200..299) throw IOException("HTTP $status")
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val data = JSONObject(body).optJSONArray("data") ?: throw IOException("目录响应缺少数据")
            task.resumeWith(Result.success(data))
        } catch (e: Exception) {
            task.resumeWith(Result.failure(IOException("学校目录请求失败", e)))
        } finally {
            conn.disconnect()
        }
    }
}
