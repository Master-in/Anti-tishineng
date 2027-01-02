package com.runcraft.app

import android.Manifest
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.net.Uri
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.amap.api.location.AMapLocationClient
import com.amap.api.location.AMapLocationClientOption
import com.amap.api.maps.AMap
import com.amap.api.maps.CameraUpdateFactory
import com.amap.api.maps.MapView
import com.amap.api.maps.MapsInitializer
import com.amap.api.maps.model.BitmapDescriptorFactory
import com.amap.api.maps.model.LatLng as GlLatLng
import com.amap.api.maps.model.Marker
import com.amap.api.maps.model.MarkerOptions
import com.amap.api.maps.model.Polygon
import com.amap.api.maps.model.PolygonOptions
import com.amap.api.maps.model.Polyline
import com.amap.api.maps.model.PolylineOptions
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min

/**
 * 跑步工坊 3（体适能 2.0.27）— Compose + Miuix 前端。
 *
 * 这里只保留业务逻辑（规则请求、跑步会话、上传、登录、统计、地图），
 * 界面全部在 RunUi.kt 中用 Miuix 官方组件搭建。
 */
class MainActivity : ComponentActivity() {

    private lateinit var sp: SharedPreferences
    val ui = RunUiState()

    var session = Api27.Session()
    private var nodes: List<LatLng> = emptyList()
    private var speedMps = 3.0
    private var runType = 1
    private var schoolName = ""

    /* 地图 */
    private var mapView: MapView? = null
    private var aMap: AMap? = null
    private var curMarker: Marker? = null
    private var trace: Polyline? = null
    private val nodeMarkers = ArrayList<Marker>()
    private val fencePolys = ArrayList<Polygon>()
    private var mapKeyInUse = ""

    /* 运行会话 */
    private var run: RunSession? = null
    private var identify = ""
    private var rule: JSONObject? = null
    private var fence: Fence = Fence()
    private var preparing = false
    private var uploading = false
    private var finishing = false

    private val handler = Handler(Looper.getMainLooper())
    private val ticker: Runnable = Runnable {
        val r = run
        if (r != null && r.active) {
            r.tick()
            checkFence(r.position())
            updateRunUi()
            if (run?.active == true) {
                var tickMs = 1000L
                try {
                    tickMs = sp.getLong("tickMs", 1000L)
                } catch (_: Throwable) {
                }
                handler.postDelayed(ticker, tickMs)
            }
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // edge-to-edge：状态栏/导航栏透明、内容铺满全屏。窗口不再被键盘压矮，
        // 键盘高度通过 WindowInsets.ime 分发给 Compose；页面自己用 statusBarsPadding +
        // safeDrawing 底部避让（含 ime），底栏由 Miuix FloatingNavigationBar 内部的
        // navigationBars insets 定位（不含 ime），所以键盘弹出时底栏留在原位、不会上升。
        // App 固定浅色主题 → SystemBarStyle.light（透明底 + 深色图标）。
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        sp = getSharedPreferences("rc3", MODE_PRIVATE)
        loadPrefs()
        ui.tab = 0
        syncUi()
        updateRunUi()
        // 安装结果广播：PackageInstaller session.commit 的 PendingIntent 回调
        registerReceiver(installResultReceiver, IntentFilter(INSTALL_RESULT_ACTION), Context.RECEIVER_NOT_EXPORTED)
        setContent { RunCraftApp(this) }
    }

    override fun onResume() {
        super.onResume()
        mapView?.onResume()
        // 从全屏地图返回后刷新节点
        nodes = MapActivity.parseNodes(sp.getString("nodes", "") ?: "")
        redrawMap()
        updateRunUi()
    }

    override fun onPause() {
        super.onPause()
        mapView?.onPause()
        savePrefs()
    }

    override fun onDestroy() {
        handler.removeCallbacks(ticker)
        try { unregisterReceiver(installResultReceiver) } catch (_: Throwable) { }
        releaseMap()
        super.onDestroy()
    }

    /* ============================ 偏好 ============================ */

    private fun loadPrefs() {
        session.server = sp.getString("schoolUrl", "") ?: ""
        session.schoolId = sp.getString("schoolId", "") ?: ""
        session.appId = sp.getString("appId", "") ?: ""
        session.token = sp.getString("token", "") ?: ""
        session.userId = sp.getString("userId", "") ?: ""
        session.userNumber = sp.getString("userNumber", "") ?: ""
        session.username = sp.getString("username", "") ?: ""
        session.refreshToken = sp.getString("refreshToken", "") ?: ""
        session.deptId = sp.getString("deptId", "") ?: ""
        session.userType = sp.getString("userType", "student") ?: "student"
        session.schoolCode = sp.getString("schoolCode", "a") ?: "a"
        if (session.schoolCode.isEmpty()) session.schoolCode = "a"
        schoolName = sp.getString("schoolName", "") ?: ""
        speedMps = sp.getFloat("speedMps", 3.0f).toDouble()
        runType = sp.getInt("runType", 1)
        nodes = MapActivity.parseNodes(sp.getString("nodes", "") ?: "")
    }

    private fun savePrefs() {
        sp.edit()
            .putString("schoolName", schoolName)
            .putString("schoolUrl", session.server)
            .putString("schoolId", session.schoolId)
            .putString("schoolCode", session.schoolCode)
            .putString("appId", session.appId)
            .putString("token", session.token)
            .putString("userId", session.userId)
            .putString("userNumber", session.userNumber)
            .putString("username", session.username)
            .putString("refreshToken", session.refreshToken)
            .putString("deptId", session.deptId)
            .putString("userType", session.userType)
            .putFloat("speedMps", speedMps.toFloat())
            .putInt("runType", runType)
            .putString("nodes", MapActivity.encodeNodes(nodes))
            .apply()
    }

    /** 把会话/配置同步到 Compose 状态。 */
    private fun syncUi() {
        ui.loggedIn = session.token.isNotEmpty()
        ui.userNumber = session.userNumber
        ui.userName = session.username
        ui.userId = session.userId
        ui.deptId = session.deptId
        ui.schoolName = schoolName
        ui.schoolLabel = if (schoolName.isNotEmpty()) schoolName else session.schoolId
        ui.speedMps = speedMps.toFloat()
        ui.speedText = String.format(Locale.US, "%.1f m/s", speedMps)
        ui.runType = runType
        ui.mapKey = sp.getString("mapKey", "") ?: ""
        ui.version = ui.version + 1
    }

    /* ============================ 地图 ============================ */

    /**
     * 供 Compose AndroidView 调用：返回已初始化好的 MapView（同一 key 只创建一次）。
     */
    fun mapViewForCompose(): MapView? {
        val key = sp.getString("mapKey", "")?.trim() ?: ""
        if (key.isEmpty()) return null
        if (mapView != null && key == mapKeyInUse) return mapView
        releaseMap()
        try {
            MapsInitializer.updatePrivacyShow(applicationContext, true, true)
            MapsInitializer.updatePrivacyAgree(applicationContext, true)
            MapsInitializer.initialize(applicationContext)
            MapsInitializer.setApiKey(key)
            val mv = MapView(this)
            mv.onCreate(null)
            mapView = mv
            mapKeyInUse = key
            val am = mv.map
            aMap = am
            am.uiSettings.setZoomControlsEnabled(false)
            am.uiSettings.setRotateGesturesEnabled(false)
            am.uiSettings.setTiltGesturesEnabled(false)
            am.uiSettings.setMyLocationButtonEnabled(false)
            am.setOnMapClickListener(object : AMap.OnMapClickListener {
                override fun onMapClick(p0: GlLatLng?) {
                    if (run?.active == true) return
                    startActivity(Intent(this@MainActivity, MapActivity::class.java))
                }
            })
            redrawMap()
            requestMiniLocate()
            return mv
        } catch (t: Throwable) {
            ui.runLog = "地图初始化失败：$t"
            return null
        }
    }

    /** 定位权限请求结果（Activity Result API，替代已弃用的 onRequestPermissionsResult）。 */
    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants[Manifest.permission.ACCESS_FINE_LOCATION] == true) {
            startMiniLocate()
        }
    }

    private fun requestMiniLocate() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
            != PackageManager.PERMISSION_GRANTED
        ) {
            locationPermissionLauncher.launch(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            )
            return
        }
        startMiniLocate()
    }

    private fun startMiniLocate() {
        if (aMap == null) return
        try {
            val key = sp.getString("mapKey", "")?.trim() ?: ""
            AMapLocationClient.updatePrivacyShow(applicationContext, true, true)
            AMapLocationClient.updatePrivacyAgree(applicationContext, true)
            AMapLocationClient.setApiKey(key)
            val c = AMapLocationClient(applicationContext)
            val opt = AMapLocationClientOption()
            opt.setOnceLocation(true)
            opt.setNeedAddress(false)
            opt.setGpsFirst(true)
            opt.setLocationPurpose(AMapLocationClientOption.AMapLocationPurpose.Sport)
            c.setLocationOption(opt)
            c.setLocationListener { loc ->
                if (loc == null || loc.errorCode != 0 || aMap == null) return@setLocationListener
                runOnUiThread {
                    if (aMap != null && (nodes.isEmpty() || curMarker == null)) {
                        aMap?.moveCamera(
                            CameraUpdateFactory.newLatLngZoom(GlLatLng(loc.latitude, loc.longitude), 17f)
                        )
                    }
                }
            }
            c.startLocation()
        } catch (_: Throwable) {
        }
    }

    fun releaseMapForCompose() {
        releaseMap()
    }

    private fun releaseMap() {
        nodeMarkers.clear()
        fencePolys.clear()
        curMarker = null
        trace = null
        aMap = null
        mapView?.let {
            try {
                it.onPause()
                it.onDestroy()
            } catch (_: Throwable) {
            }
        }
        mapView = null
        mapKeyInUse = ""
    }

    /** 迷你地图“当前位置”图标：白色圆底 + 主色描边 + 指向箭头。 */
    private fun makeRunArrowBitmap(sizePx: Int, bearing: Float): Bitmap {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val cx = sizePx / 2f
        val cy = sizePx / 2f
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.style = Paint.Style.FILL
        p.color = 0x333482FF
        c.drawCircle(cx, cy, sizePx * 0.50f, p)
        p.color = 0xFFFFFFFF.toInt()
        c.drawCircle(cx, cy, sizePx * 0.34f, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = Math.max(2f, sizePx * 0.05f)
        p.color = 0xFF3482FF.toInt()
        c.drawCircle(cx, cy, sizePx * 0.34f, p)
        p.style = Paint.Style.FILL
        c.save()
        c.rotate(bearing, cx, cy)
        val path = Path()
        path.moveTo(cx, cy - sizePx * 0.24f)
        path.lineTo(cx + sizePx * 0.17f, cy + sizePx * 0.21f)
        path.lineTo(cx, cy + sizePx * 0.11f)
        path.lineTo(cx - sizePx * 0.17f, cy + sizePx * 0.21f)
        path.close()
        c.drawPath(path, p)
        c.restore()
        return bmp
    }

    /** 当前前进方向（0=正北，顺时针度）。 */
    private fun currentBearing(): Float {
        val r = run
        if (r == null || nodes.size < 2) return 0f
        val idx = min(r.seg + 1, nodes.size - 1)
        val from = r.position()
        val to = nodes[idx]
        var dLat = to.latitude - from.latitude
        var dLng = to.longitude - from.longitude
        if (abs(dLat) < 1e-12 && abs(dLng) < 1e-12) {
            val a = nodes[nodes.size - 2]
            val b = nodes[nodes.size - 1]
            dLat = b.latitude - a.latitude
            dLng = b.longitude - a.longitude
        }
        val deg = Math.toDegrees(atan2(dLng * cos(Math.toRadians(from.latitude)), dLat))
        return ((deg + 360.0) % 360.0).toFloat()
    }

    private fun redrawMap() {
        val am = aMap ?: return
        for (m in nodeMarkers) m.remove()
        nodeMarkers.clear()
        trace?.remove()
        trace = null
        curMarker?.remove()
        curMarker = null
        val po = PolylineOptions()
        for (i in nodes.indices) {
            val p = nodes[i]
            val gl = GlLatLng(p.latitude, p.longitude)
            po.add(gl)
            nodeMarkers.add(
                am.addMarker(
                    MarkerOptions().position(gl).title((i + 1).toString())
                        .icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_AZURE))
                )
            )
        }
        if (nodes.isNotEmpty()) {
            po.width(dp(4).toFloat()).color(0xFF3482FF.toInt())
            trace = am.addPolyline(po)
            val first = run?.position() ?: nodes[0]
            curMarker = am.addMarker(
                MarkerOptions()
                    .position(GlLatLng(first.latitude, first.longitude))
                    .icon(BitmapDescriptorFactory.fromBitmap(makeRunArrowBitmap(dp(34), currentBearing())))
                    .anchor(0.5f, 0.5f)
                    .title("当前位置")
            )
            am.moveCamera(CameraUpdateFactory.newLatLngZoom(GlLatLng(first.latitude, first.longitude), 17f))
        }
        drawFenceOnMap()
        updateRunUi()
    }

    /** 电子围栏：进入恢复 / 离开暂停。 */
    private fun checkFence(pos: LatLng) {
        val r = run
        if (r == null || !fence.enabled) return
        val changed = fence.update(pos)
        r.setFencePaused(fence.outside)
        if (changed) {
            if (fence.outside) {
                ui.runLog = "已偏离跑步规定区域，已暂停计时（位置继续沿轨迹前进，回到围栏内自动恢复）"
                toast("已偏离规定区域，暂停计时")
            } else {
                ui.runLog = "已进入跑步规定区域，已恢复计时"
                toast("已进入规定区域，恢复计时")
            }
        }
    }

    private fun drawFenceOnMap() {
        for (p in fencePolys) {
            try {
                p.remove()
            } catch (_: Throwable) {
            }
        }
        fencePolys.clear()
        val am = aMap ?: return

        // 开跑后使用规则里的围栏；还没开跑（没拿到规则）时用 prefs 里保存的 geofence
        var polys: List<Fence.Polygon> = fence.polys
        if (!fence.enabled || polys.isEmpty()) {
            val geo = sp.getString("geofence", "") ?: ""
            if (geo.isEmpty() || geo == "null") return
            try {
                val f = Fence.fromRule(JSONObject().put("geofence", geo))
                polys = f.polys
            } catch (_: Throwable) {
                return
            }
        }
        for (fp in polys) {
            val pts = ArrayList<GlLatLng>()
            for (q in fp.pts) pts.add(GlLatLng(q.latitude, q.longitude))
            if (pts.size < 3) continue
            val po = PolygonOptions().addAll(pts)
                .strokeWidth(dp(3).toFloat()).strokeColor(0xFF1E88E5.toInt()).fillColor(0x331E88E5)
            try {
                fencePolys.add(am.addPolygon(po))
            } catch (_: Throwable) {
            }
        }
    }

    /* ============================ 跑步状态 ============================ */

    /** 生效的“合格标准”（进度条与提交前校验共用）。 */
    private data class Standard(
        val startSec: Int,      // 合格时间下限（秒）
        val endSec: Int,        // 合格时间上限（秒）；-1 = 不设上限
        val rangeM: Double,     // 合格距离（米）
        val steps: Int,         // 达标步数
    )

    /**
     * 官方 u55.a.y0() / u55.c() / u55.b() 的“生效合格标准”：
     *  - y0()：按配速（1000/speed 秒/公里）命中 speedRules 的 startSpeed~endSpeed 档位时，
     *    startTime/endTime/distance/step 整组覆盖；未命中用 default*（缺失则保持规则原值）；
     *  - c()：已跑距离超过目标距离后，合格时间上限 = ceil(endQualifiedTime × 已跑 ÷ 目标) 分钟；-1 = 不设上限；
     *  - b()：isStepRecursion≠0 且超过目标距离时，达标步数 = ceil(step × 已跑 ÷ 目标)；否则恒为 step。
     * 每次调用都按当前 speed / ranMeters 重算：运行中切换速度会即时切换档位，跑过目标距离后上限跟着放大。
     */
    private fun effectiveStandard(speed: Double, ranMeters: Double): Standard {
        val rl = rule
        var baseStartMin = rl?.optDouble("startQualifiedTime", 4.0) ?: 4.0
        var baseEndMin = rl?.optDouble("endQualifiedTime", 20.0) ?: 20.0
        var baseRangeKm = rl?.optDouble("totalRange", 1.0) ?: 1.0
        var baseSteps = rl?.optInt("step", 1000) ?: 1000
        val speedRules = rl?.optJSONArray("speedRules")
        if (speedRules != null && speedRules.length() > 0) {
            val paceSec = if (speed > 0.0) 1000.0 / speed else 0.0
            var hit: JSONObject? = null
            for (i in 0 until speedRules.length()) {
                val it = speedRules.optJSONObject(i) ?: continue
                val lo = it.optDouble("startSpeed", -1.0)
                val hi = it.optDouble("endSpeed", -1.0)
                if (lo >= 0.0 && hi >= 0.0 && paceSec >= Math.min(lo, hi) && paceSec <= Math.max(lo, hi)) {
                    hit = it
                    break
                }
            }
            if (hit != null) {
                baseStartMin = hit.optDouble("startTime", baseStartMin)
                baseEndMin = hit.optDouble("endTime", baseEndMin)
                baseRangeKm = hit.optDouble("distance", baseRangeKm)
                baseSteps = hit.optInt("step", baseSteps)
            } else {
                baseStartMin = rl.optDouble("defaultStartQualifiedTime", baseStartMin)
                baseEndMin = rl.optDouble("defaultEndQualifiedTime", baseEndMin)
                baseRangeKm = rl.optDouble("defaultTotalRange", baseRangeKm)
                baseSteps = rl.optInt("defaultStep", baseSteps)
            }
        }
        val goalRangeM = Math.max(0.0, baseRangeKm) * 1000.0
        val startSec = Math.max(1, Math.round(Math.max(0.0, baseStartMin) * 60.0).toInt())
        val endSec = when {
            baseEndMin < 0.0 -> -1
            goalRangeM > 0.0 && ranMeters > goalRangeM ->
                Math.ceil(baseEndMin * ranMeters / goalRangeM).toInt() * 60
            else -> Math.round(baseEndMin * 60.0).toInt()
        }
        val stepRecursion = rl?.optInt("isStepRecursion", 0) ?: 0
        val goalSteps = if (stepRecursion != 0 && goalRangeM > 0.0 && ranMeters > goalRangeM) {
            Math.ceil(baseSteps * ranMeters / goalRangeM).toInt()
        } else {
            baseSteps
        }
        return Standard(startSec, endSec, goalRangeM, Math.max(1, goalSteps))
    }

    private fun updateRunUi() {
        val r = run
        if (r != null && (r.active || r.elapsedSec > 0)) {
            val fenceText = when {
                !fence.enabled -> "围栏：未启用"
                fence.outside -> "围栏：已偏离（暂停计时）"
                else -> "围栏：区域内"
            }
            // 顶部只显示节点 / 围栏 / 运行状态；时长、步数、距离由下面的达标进度条展示
            ui.runState = String.format(
                Locale.US,
                "节点 %d/%d　%s\n%s",
                min(r.seg + 1, nodes.size), nodes.size,
                if (r.active) "运行中" else "已结束", fenceText
            )
            // 达标进度：与提交前校验用同一份“生效合格标准”（规则 → speedRules 配速档位 → 随已跑距离动态放大）
            val std = effectiveStandard(r.speed(), r.distanceMeters)
            ui.progShow = true
            ui.progSec = r.elapsedSec
            ui.progSecTotal = std.startSec
            ui.progSecMax = if (std.endSec > 0) Math.max(std.startSec, std.endSec) else std.endSec
            ui.progSteps = r.totalSteps()
            ui.progStepsTotal = Math.max(1, std.steps)
            ui.progDistM = r.distanceMeters.toFloat()
            ui.progDistTotalM = std.rangeM.toFloat()
            if (curMarker != null && r.active) {
                val p = r.position()
                curMarker?.setPosition(GlLatLng(p.latitude, p.longitude))
                curMarker?.setIcon(
                    BitmapDescriptorFactory.fromBitmap(makeRunArrowBitmap(dp(34), currentBearing()))
                )
                aMap?.moveCamera(
                    CameraUpdateFactory.newLatLngZoom(GlLatLng(p.latitude, p.longitude), 17f)
                )
            }
        } else {
            ui.progShow = false
            ui.runState = String.format(
                Locale.US,
                "已选 %d 个节点　路线 %.0f m\n点地图进入全屏选点；点「开始」后沿节点直线自动运动，到最后一个节点自动结束提交。",
                nodes.size, GeoEngine.polylineLength(nodes)
            )
        }
    }

    /* ============================ 开始 / 结束 ============================ */

    fun onStartClick() {
        if (run?.active == true) {
            doFinish(false)
            return
        }
        if (preparing || uploading) return
        if (session.token.isEmpty()) {
            toast("请先在「账号」页登录")
            ui.tab = 1
            return
        }
        if (nodes.size < 2) {
            toast("至少需要 2 个节点，请点地图进入全屏选点")
            return
        }
        if (speedMps <= 0) {
            toast("请调节速率（>0 m/s）")
            return
        }
        preparing = true
        ui.startText = "获取规则…"
        ui.runLog = "正在请求 exerciseSettingV2…"
        val useNodes = ArrayList(nodes)
        val useRunType = runType
        val first = useNodes[0]
        Thread({
            val sr = Api27.fetchSetting(
                applicationContext, session, useRunType, first.latitude, first.longitude
            )
            runOnUiThread {
                preparing = false
                ui.startText = "开始"
                if (isFinishing) return@runOnUiThread
                if (!sr.ok) {
                    if (sr.message.contains("达标")) {
                        ui.reachDialog = true
                        ui.runLog = sr.message
                    } else {
                        ui.runLog = "规则请求失败：" + sr.message + "\n" + Api27.truncate(sr.raw)
                    }
                    return@runOnUiThread
                }
                rule = sr.data
                identify = sr.identify
                // 服务器下发的电子围栏存进 prefs：大地图（MapActivity）用它画蓝色跑步范围框
                try {
                    val geo = rule?.opt("geofence")
                    if (geo != null) sp.edit().putString("geofence", geo.toString()).apply()
                } catch (_: Throwable) {
                }
                try {
                    // 用“拿到规则这一瞬间”的当前速度/步频（准备期间用户可能又拖过速率滑块）
                    val startSpeed = speedMps
                    run = RunSession(useNodes, startSpeed, cadenceFor(startSpeed), useRunType, System.currentTimeMillis())
                } catch (e: Exception) {
                    ui.runLog = "启动失败：$e"
                    return@runOnUiThread
                }
                run?.setListener(RunSession.Listener { runOnUiThread { doFinish(true) } })
                run?.begin()
                finishing = false
                fence = Fence.fromRule(rule)
                run?.setFencePaused(false)
                val rr = run
                if (rr != null && fence.enabled) {
                    fence.update(rr.position())
                    rr.setFencePaused(fence.outside)
                }
                ui.startText = "结束并提交"
                ui.runLog = "identify=" + identify + "\n规则 totalRange=" + (rule?.optString("totalRange") ?: "") +
                    "，startQualifiedTime=" + (rule?.optString("startQualifiedTime") ?: "") +
                    "，minSaveRange=" + (rule?.optString("minSaveRange") ?: "") +
                    "，face=" + (rule?.optString("isStartFace") ?: "") +
                    "/" + (rule?.optString("isEndFace") ?: "")
                ui.runLog = ui.runLog + if (fence.enabled) {
                    "\n电子围栏：已加载 " + fence.polys.size + " 个多边形" +
                        (if (fence.outside) "（起点在围栏外，暂停计时）" else "（起点在围栏内）")
                } else {
                    "\n电子围栏：规则未下发 geofence，不启用"
                }
                redrawMap()
                updateRunUi()
                handler.postDelayed(ticker, 1000)
            }
        }, "rc3-setting").start()
    }

    private fun doFinish(auto: Boolean) {
        val r = run
        if (r == null || uploading || finishing) return
        if (!r.active && r.elapsedSec < 1) return
        finishing = true
        handler.removeCallbacks(ticker)
        r.finish()
        val res = r.snapshot()
        Log.d("RC3", "doFinish A auto=$auto dur=${res.durationSec} pts=${res.points.size} dist=${res.distanceMeters}")
        if (res.durationSec < 1) {
            ui.runLog = "时长不足 1 秒，未上传。"
            ui.startText = "开始"
            finishing = false
            return
        }
        uploading = true
        ui.startText = "上传中…"
        val payload = buildPayload(res)
        Log.d("RC3", "doFinish D payload len=${payload.toString().length}")

        if (sp.getBoolean("dryRun", false)) {
            try {
                val pf = File(filesDir, "rc_payload.json")
                FileOutputStream(pf).use { it.write(payload.toString().toByteArray(StandardCharsets.UTF_8)) }
            } catch (t: Throwable) {
                Log.d("RC3", "payload save EX $t")
            }
            finishing = false
            uploading = false
            ui.startText = "开始"
            ui.runLog = String.format(
                Locale.US, "本地演练完成（dryRun，未上传）：%s，%.3f km，%d 点",
                TrackEngine.formatSportTime(res.durationSec), res.distanceMeters / 1000.0, res.points.size
            )
            updateRunUi()
            return
        }

        val invalid = validateBeforeUpload(res)
        if (invalid != null) {
            Log.d("RC3", "upload blocked: $invalid")
            finishing = false
            uploading = false
            ui.startText = "开始"
            ui.runLog = "数据校验未通过，未上传：$invalid"
            updateRunUi()
            return
        }
        Log.d("RC3", "doFinish validation ok")
        ui.runLog = (if (auto) "已到达最后一个节点，自动结束" else "已结束") +
            String.format(
                Locale.US, "：%s，%.3f km，%d 点",
                TrackEngine.formatSportTime(res.durationSec), res.distanceMeters / 1000.0, res.points.size
            ) + "\n正在上传 addExerciseRecord…"
        Thread({
            val ur = Api27.addExerciseRecord(applicationContext, session, payload)
            runOnUiThread {
                uploading = false
                ui.startText = "开始"
                ui.runLog = (if (ur.ok) "✔ " else "✘ ") + ur.message
                updateRunUi()
                if (ur.ok) {
                    toast("上传成功")
                    refreshStats()
                }
            }
        }, "rc3-upload").start()
    }

    /** 上传前的数据体检：明显不合理就不上传。 */
    private fun validateBeforeUpload(res: TrackEngine.Result): String? {
        if (identify.isEmpty()) return "缺少 identify"
        val dur = res.durationSec
        val dist = res.distanceMeters
        // 与进度条同一份“生效标准”：按当前速度档位（speedRules）+ 已跑距离（动态上限）计算，不写死 4~20 分钟 / 1000 步
        val std = effectiveStandard(speedMps, dist)
        if (dur < std.startSec) return "时长 ${dur}s 不足合格时间下限 ${std.startSec / 60} 分钟"
        if (std.endSec > 0 && dur > std.endSec) {
            return "时长 ${dur}s 超过合格时间上限 ${std.endSec / 60} 分钟（已跑 " +
                String.format(Locale.US, "%.2f", dist / 1000.0) + " km 对应的动态上限）"
        }
        if (dist < std.rangeM) {
            return "距离 ${Math.round(dist)}m 未达合格距离 " + String.format(Locale.US, "%.2f", std.rangeM / 1000.0) + " km"
        }
        if (dist > 2500) return "距离 ${Math.round(dist)}m 超过 2.5 km"
        var limit = 3.33
        try {
            val ls = rule?.optString("limitSpeed", "") ?: ""
            if (ls.isNotEmpty()) limit = ls.toDouble()
        } catch (_: Throwable) {
        }
        val avg = dist / Math.max(1L, dur)
        if (avg < 1.0 || avg > limit) {
            return "均速 " + String.format(Locale.US, "%.2f", avg) + " m/s 异常（限 $limit）"
        }
        var maxV = 0.0
        for (p in res.points) maxV = Math.max(maxV, p.speed.toDouble())
        if (maxV > 5.0) {
            return "有测速点超限 " + String.format(Locale.US, "%.2f", maxV) + " m/s（上限 5.0）"
        }
        var totalSteps = 0
        for (s in res.steps) totalSteps += s ?: 0
        if (totalSteps < std.steps) return "步数 $totalSteps < 达标步数 ${std.steps}"
        for (i in 0 until res.steps.size - 1) {
            val cad = res.steps[i] ?: 0
            if (cad < 80 || cad > 300) return "第 ${i + 1} 分钟步频 $cad 不在 80~300"
        }
        val stride = if (totalSteps > 0) dist / totalSteps else 0.0
        if (stride < 0.6 || stride > 2.3) {
            return "平均步幅 " + String.format(Locale.US, "%.2f", stride) + " m 不在 0.6~2.3"
        }
        if (res.points.size + 5 < dur) {
            return "轨迹点 ${res.points.size} 少于时长 $dur"
        }
        if (fence.enabled && fence.outside) return "结束时在围栏外"
        return null
    }

    private fun buildPayload(r: TrackEngine.Result): JSONObject {
        val o = JSONObject()
        try {
            for ((k, v) in Api27.commonParams(applicationContext)) o.put(k, v)
            o.put("sportType", runType)
            o.put("startTime", r.startTime)
            o.put("endTime", r.endTime)
            o.put("sportTime", r.durationSec)
            o.put("sportRange", TrackEngine.formatSportRange(r.distanceMeters))
            o.put("speed", TrackEngine.paceSpeed(r.distanceMeters, r.durationSec))
            o.put("avgSpeed", TrackEngine.avgSpeed(r.distanceMeters, r.durationSec))
            o.put("brand", "HUAWEI")
            o.put("model", "ARS-AL00")
            o.put("system", "Android")
            o.put("version", "10")
            o.put("appVersion", "2.0.26")
            o.put("stepNumbers", TrackEngine.stepsJson(r.steps))
            o.put("isSequencePoint", rule?.optString("isSequencePoint", "0") ?: "0")
            o.put("gitudeLatitude", TrackEngine.pointsJson(r.points))
            o.put("pointList", "[]")
            o.put("okPointList", "[]")
            o.put("isFaceStatus", "1")
            o.put("uploadType", 0)
            o.put("identify", identify)
            val geo = rule?.optString("geofence", "") ?: ""
            o.put("geofence", if (geo.isEmpty() || geo == "null") "[]" else geo)
            o.put("limitSpeed", rule?.optString("limitSpeed", "") ?: "")
            o.put("limitStride", rule?.optString("endStride", "") ?: "")
            o.put("limitStepFrequency", rule?.optString("endLimitStepFrequency", "") ?: "")
            o.put("gpsDistance", TrackEngine.formatSportRange(r.distanceMeters))
            o.put("d", 0)
            o.put("f", 0)
            o.put("m", 0)
            o.put("h", 0)
            // 2.0.26 commitV3_2 与 2.0.16 g.a 均在 h 之后追加 environment{deviceId,oppo,safe}
            val env = JSONObject()
            env.put("deviceId", Api27.uniqueCode(applicationContext))
            env.put("oppo", "")
            env.put("safe", "")
            o.put("environment", env)
        } catch (_: Exception) {
        }
        return o
    }

    /* ============================ 检查更新 / 流式安装 ============================ */

    private var updateApkUrl = ""
    private var updateApkSize = -1L
    private var updateIdsigUrl = ""

    /** 当前 App 的 versionName（如 3.1.1）。 */
    fun currentVersionName(): String {
        return try {
            packageManager.getPackageInfo(packageName, 0).versionName ?: ""
        } catch (_: Throwable) {
            ""
        }
    }

    /** latest 是否比 current 新（按 . 分段比较数字）。 */
    private fun isNewerVersion(latest: String, current: String): Boolean {
        fun parts(s: String) = s.trim().removePrefix("v").removePrefix("V")
            .split('.').map { p -> p.takeWhile { ch -> ch.isDigit() }.toIntOrNull() ?: 0 }
        val a = parts(latest)
        val b = parts(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val d = (a.getOrNull(i) ?: 0) - (b.getOrNull(i) ?: 0)
            if (d != 0) return d > 0
        }
        return false
    }

    /** 检查 GitHub Releases 是否有新版本。 */
    fun checkForUpdate() {
        if (ui.updateBusy) return
        ui.updateBusy = true
        ui.updateHasNew = false
        ui.updateCanInstall = false
        ui.updateProgress = 0
        ui.updateStage = "checking"
        ui.updateTag = ""
        ui.updateNotes = ""
        ui.updateMsg = "正在检查更新…"
        Thread({
            var msg = ""
            try {
                val conn = URL(UPDATE_API).openConnection() as HttpURLConnection
                conn.connectTimeout = 15000
                conn.readTimeout = 15000
                conn.setRequestProperty("User-Agent", "Anti-tishineng")
                conn.setRequestProperty("Accept", "application/vnd.github+json")
                val code = conn.responseCode
                if (code != 200) {
                    msg = "检查更新失败：HTTP $code"
                } else {
                    val body = conn.inputStream.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
                    // releases 列表：过滤 draft / prerelease，按版本号挑最大的一个（不依赖 latest 标记）
                    val arr = JSONArray(body)
                    var best: JSONObject? = null
                    var bestTag = ""
                    for (i in 0 until arr.length()) {
                        val rel = arr.optJSONObject(i) ?: continue
                        if (rel.optBoolean("draft", false) || rel.optBoolean("prerelease", false)) continue
                        val tg = rel.optString("tag_name", "").trim()
                        if (tg.isEmpty()) continue
                        if (best == null || isNewerVersion(tg, bestTag)) {
                            best = rel
                            bestTag = tg
                        }
                    }
                    val cur = currentVersionName()
                    if (best == null) {
                        msg = "检查更新失败：没有可用的 Release"
                    } else if (isNewerVersion(bestTag, cur)) {
                        val notes = best.optString("body", "").trim()
                        var apkUrl = ""
                        var apkSize = -1L
                        var idsigUrl = ""
                        val assets = best.optJSONArray("assets")
                        if (assets != null) {
                            for (i in 0 until assets.length()) {
                                val a = assets.optJSONObject(i) ?: continue
                                when (a.optString("name", "")) {
                                    "app-release.apk" -> {
                                        apkUrl = a.optString("browser_download_url", "")
                                        apkSize = a.optLong("size", -1L)
                                    }
                                    "app-release.apk.idsig" -> idsigUrl = a.optString("browser_download_url", "")
                                }
                            }
                        }
                        updateApkUrl = apkUrl
                        updateApkSize = apkSize
                        updateIdsigUrl = idsigUrl
                        runOnUiThread {
                            ui.updateTag = bestTag
                            ui.updateHasNew = true
                            ui.updateCanInstall = apkUrl.isNotEmpty()
                            ui.updateNotes = notes.take(400)
                            ui.updateMsg = if (apkUrl.isNotEmpty()) "发现新版本 $bestTag（当前 v$cur）"
                                           else "发现新版本 $bestTag，但 Release 里没有 app-release.apk"
                        }
                    } else {
                        msg = "当前已是最新版本（v$cur，GitHub 最新 Release $bestTag）"
                    }
                }
            } catch (e: Throwable) {
                msg = "检查更新失败：" + (e.message ?: e.javaClass.simpleName)
            }
            runOnUiThread {
                ui.updateBusy = false
                ui.updateStage = ""
                if (msg.isNotEmpty()) ui.updateMsg = msg
            }
        }, "rc3-update-check").start()
    }

    /** 打开 GitHub 下载地址（跟随 302 到 objects.githubusercontent.com）。 */
    private fun openUpdateStream(url: String): HttpURLConnection {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.instanceFollowRedirects = true
        conn.connectTimeout = 20000
        conn.readTimeout = 30000
        conn.setRequestProperty("User-Agent", "Anti-tishineng")
        return conn
    }

    /** 下载 v4 签名旁路文件（.idsig），保存到 filesDir/update 下。 */
    private fun saveIdsig(url: String): File? {
        if (url.isEmpty()) return null
        return try {
            val dir = File(filesDir, "update").apply { mkdirs() }
            val dst = File(dir, "app-release.apk.idsig")
            val conn = openUpdateStream(url)
            try {
                if (conn.responseCode == 200) {
                    conn.inputStream.use { input -> FileOutputStream(dst).use { out -> input.copyTo(out) } }
                }
            } finally {
                conn.disconnect()
            }
            dst
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * 下载更新：边下载边写入系统安装会话（PackageInstaller.Session.openWrite，流式写入），
     * 再 commit 调起系统安装确认界面。v4 签名的 .idsig 一并下载保存（系统级增量/流式安装由系统安装器决定）。
     */
    fun installUpdate() {
        if (ui.updateBusy) return
        if (!ui.updateHasNew || updateApkUrl.isEmpty()) { toast("请先检查更新"); return }
        if (!packageManager.canRequestPackageInstalls()) {
            toast("请先允许「安装未知应用」")
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            } catch (_: Throwable) { }
            return
        }
        ui.updateBusy = true
        ui.updateProgress = 0
        ui.updateStage = "installing"
        ui.updateMsg = "正在下载并写入安装会话…"
        Thread({ doStreamInstall() }, "rc3-update-install").start()
    }

    private fun doStreamInstall() {
        val apkUrl = updateApkUrl
        val idsigUrl = updateIdsigUrl
        var session: PackageInstaller.Session? = null
        try {
            val installer = applicationContext.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            params.setAppPackageName(packageName)
            if (updateApkSize > 0) params.setSize(updateApkSize)
            val sid = installer.createSession(params)
            session = installer.openSession(sid)

            val conn = openUpdateStream(apkUrl)
            val code = conn.responseCode
            if (code != 200) throw RuntimeException("下载失败：HTTP $code")
            val total = if (updateApkSize > 0) updateApkSize else conn.contentLengthLong
            val out = session.openWrite("base.apk", 0, total)
            try {
                conn.inputStream.use { input ->
                    val buf = ByteArray(64 * 1024)
                    var read = 0L
                    var lastReport = -1
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        read += n
                        if (total > 0) {
                            val pct = (read * 100 / total).toInt().coerceIn(0, 100)
                            if (pct != lastReport) {
                                lastReport = pct
                                runOnUiThread { ui.updateProgress = pct }
                            }
                        }
                    }
                }
                out.flush()
                session.fsync(out)
            } finally {
                try { out.close() } catch (_: Throwable) { }
                conn.disconnect()
            }

            // v4 签名旁路文件（.idsig）一起保存到 filesDir/update/
            saveIdsig(idsigUrl)

            val pi = PendingIntent.getBroadcast(
                this, 0,
                Intent(INSTALL_RESULT_ACTION).setPackage(packageName),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            )
            session.commit(pi.intentSender)
            runOnUiThread { ui.updateMsg = "已提交安装，请在系统安装界面确认…" }
        } catch (e: Throwable) {
            try { session?.abandon() } catch (_: Throwable) { }
            runOnUiThread {
                ui.updateBusy = false
                ui.updateStage = ""
                ui.updateMsg = "安装失败：" + (e.message ?: e.javaClass.simpleName)
            }
        } finally {
            try { session?.close() } catch (_: Throwable) { }
        }
    }

    /** 系统安装结果广播（PackageInstaller commit 的 PendingIntent 回调）。 */
    private val installResultReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent == null) return
            val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
            when (status) {
                PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                    @Suppress("DEPRECATION")
                    val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                    if (confirm != null) {
                        confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        try { startActivity(confirm) } catch (_: Throwable) { }
                    }
                    ui.updateMsg = "等待在系统安装界面确认…"
                }
                PackageInstaller.STATUS_SUCCESS -> {
                    ui.updateBusy = false
                    ui.updateProgress = 100
                    ui.updateStage = ""
                    ui.updateMsg = "安装成功（重启应用后生效）"
                }
                else -> {
                    val detail = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: ""
                    ui.updateBusy = false
                    ui.updateStage = ""
                    ui.updateMsg = "安装失败（status=$status）$detail"
                }
            }
        }
    }

    /* ============================ 账号 ============================ */

    fun doLogin(user: String, pass: String) {
        if (session.schoolId.isEmpty() || session.server.isEmpty()) {
            ui.loginMsg = "请先选择学校"
            return
        }
        if (user.isEmpty() || pass.isEmpty()) {
            ui.loginMsg = "请输入账号和密码"
            return
        }
        ui.loginBusy = true
        ui.loginMsg = "正在登录…"
        Thread({
            val r = Api27.login(
                applicationContext, session.server, session.schoolId, session.schoolCode,
                user, pass, session.appId, session.userType
            )
            if (r.ok) Api27.fetchAppId(applicationContext, r.session)
            runOnUiThread {
                ui.loginBusy = false
                if (r.ok) {
                    val keepCode = session.schoolCode
                    session = r.session
                    session.schoolCode = keepCode
                    ui.cookieValid = true
                    savePrefs()
                    syncUi()
                    ui.loginMsg = "登录成功"
                    refreshStats()
                    toast("登录成功")
                } else {
                    ui.loginMsg = r.message
                }
            }
        }, "rc3-login").start()
    }

    fun logout() {
        session.token = ""
        session.userId = ""
        session.refreshToken = ""
        session.deptId = ""
        savePrefs()
        syncUi()
    }

    fun refreshStats() {
        if (!ui.loggedIn) return
        ui.accountText = "加载中…"
        Thread({
            val st = Api27.fetchStats(applicationContext, session)
            val bad = !st.ok && (st.raw.contains("Invalid access token") || st.raw.contains("\"code\":401"))
            val today = if (st.ok) Api27.fetchTodayRange(applicationContext, session) else -1.0
            runOnUiThread {
                if (!ui.loggedIn) return@runOnUiThread
                if (bad) {
                    ui.cookieValid = false
                    ui.accountText = "登录状态已失效（cookie/token 无效）"
                } else if (st.ok) {
                    ui.cookieValid = true
                    ui.accountText = String.format(Locale.US, "%.3f km", st.runSportRange) +
                        "\n有效次数 " + st.succeed + "　有效时间 " + st.sumTime + " 小时"
                } else {
                    ui.accountText = "获取失败：" + st.message
                }
                if (today >= 0.0) {
                    ui.todayRangeKm = today.toFloat()
                    ui.todayReached = today >= 2.4
                }
            }
        }, "rc3-stats").start()
    }

    /* ============================ 学校选择 / 设置 ============================ */

    fun openSchoolDialog() {
        ui.schoolKeyword = ""
        ui.schoolMsg = "先输入学校名，再点搜索"
        ui.schoolResults = emptyList()
        ui.schoolDialog = true
    }

    fun searchSchool(keyword: String) {
        val kw = keyword.trim()
        if (kw.length < 2) {
            ui.schoolMsg = "请输入至少 2 个字"
            return
        }
        ui.schoolMsg = "搜索中…"
        ui.schoolResults = emptyList()
        Thread({
            val all = loadSchoolDirectory()
            val hits = all.filter { it.name.contains(kw) }
            runOnUiThread {
                ui.schoolResults = hits.take(80)
                ui.schoolMsg = when {
                    all.isEmpty() -> "学校目录获取失败（网络）"
                    hits.isEmpty() -> "未找到「$kw」（目录共 ${all.size} 所）"
                    else -> "找到 ${hits.size} 所学校"
                }
            }
        }, "rc3-school").start()
    }

    /* ---- 学校目录：/app/searchSchool 已 404，改用 m.boxkj.com 的省份+学校接口，本地缓存后按名字过滤 ---- */

    private fun loadSchoolDirectory(): List<Api27.School> {
        val f = File(filesDir, "schools.json")
        if (f.exists() && f.length() > 100) {
            try {
                return parseSchoolDir(f.readText(Charsets.UTF_8))
            } catch (_: Throwable) {
            }
        }
        val list = fetchSchoolDirectory()
        if (list.isNotEmpty()) {
            try {
                f.writeText(serializeSchoolDir(list), Charsets.UTF_8)
            } catch (_: Throwable) {
            }
        }
        return list
    }

    private fun parseSchoolDir(json: String): List<Api27.School> {
        val arr = JSONArray(json)
        val out = ArrayList<Api27.School>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val s = Api27.School()
            s.id = o.optString("id")
            s.code = o.optString("code")
            s.name = o.optString("name")
            s.url = o.optString("url")
            s.openId = o.optString("openId")
            s.province = o.optString("province")
            out.add(s)
        }
        return out
    }

    private fun serializeSchoolDir(list: List<Api27.School>): String {
        val arr = JSONArray()
        for (s in list) {
            val o = JSONObject()
            o.put("id", s.id)
            o.put("code", s.code)
            o.put("name", s.name)
            o.put("url", s.url)
            o.put("openId", s.openId)
            o.put("province", s.province)
            arr.put(o)
        }
        return arr.toString()
    }

    private fun fetchSchoolDirectory(): List<Api27.School> {
        val out = ArrayList<Api27.School>()
        val provs = JSONObject(
            httpPostForm("https://m.boxkj.com/app/province/findAllProvince", "")
        ).optJSONArray("data") ?: return out
        for (i in 0 until provs.length()) {
            val p = provs.getJSONObject(i)
            val pid = p.optString("province_id")
            val pname = p.optString("province_name")
            try {
                val body = httpPostForm(
                    "https://m.boxkj.com/app/sch/listSchoolByProvinceId",
                    "provinceId=" + URLEncoder.encode(pid, "UTF-8")
                )
                val arr = JSONObject(body).optJSONArray("data") ?: continue
                for (j in 0 until arr.length()) {
                    val o = arr.getJSONObject(j)
                    val s = Api27.School()
                    s.id = o.optString("school_id")
                    s.code = o.optString("schoolCode")
                    s.name = o.optString("school_name")
                    val lan = o.optString("lan_url")
                    s.url = if (lan.isNotEmpty()) lan else o.optString("school_url")
                    s.openId = o.optString("openId")
                    s.province = pname
                    out.add(s)
                }
            } catch (_: Throwable) {
            }
        }
        return out
    }

    private fun httpPostForm(url: String, form: String): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.connectTimeout = 15000
            conn.readTimeout = 15000
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            conn.setRequestProperty("User-Agent", "okhttp/4.9.0")
            conn.outputStream.use { it.write(form.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val ins = if (code in 200..299) conn.inputStream else conn.errorStream
            return ins?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
        } finally {
            conn.disconnect()
        }
    }

    fun pickSchool(s: Api27.School) {
        schoolName = s.name
        session.schoolId = s.id
        session.schoolCode = s.code
        session.server = Api27.normalizeServer(s.url)
        session.appId = s.openId
        session.userType = "student"
        savePrefs()
        syncUi()
        ui.schoolDialog = false
    }

    fun saveSpeed(v: Double) {
        speedMps = v
        run?.setSpeed(v)
        run?.setCadence(cadenceFor(v))   // 步长随速度变化：由设定速度换算基准步频，并立即生效
        ui.speedMps = v.toFloat()
        ui.speedText = String.format(Locale.US, "%.1f m/s", v)
        sp.edit().putFloat("speedMps", v.toFloat()).apply()
        // 运行中切换速度：马上按新速度重算达标进度与 speedRules 配速档位（下限/上限/目标距离/目标步数），不等下一 tick
        if (run?.active == true) updateRunUi()
    }

    /**
     * 随速度变化的步长模型 → 基准步频（步/分）。步频 = 速度 × 60 ÷ 步长。
     *  1) 步行（v ≤ 1.6 m/s）：步长随速度线性变长，L = 0.40 + 0.155·v（m）。
     *     由 Winiarski 2019 年轻女性三档实测（1.04/1.32/1.62 m/s → 步长 0.56/0.61/0.65 m）拟合；
     *  2) 跑步（1.6 < v ≤ 5.0 m/s）：步频随速度线性上升 148 → 180 步/分，
     *     步长 = v×60÷步频 继续随速度变长；
     *  3) 冲刺（v > 5.0 m/s）：步频封顶 180 步/分，步长继续线性增长。
     * 例：2.0 m/s→152 步/分（步长 0.79 m）；3.0→161（1.12 m）；4.0→171（1.40 m）；5.0→180（1.67 m）。
     */
    private fun cadenceFor(speed: Double): Int {
        if (speed <= 0.0) return 1
        val spm = when {
            speed <= WALK_MAX_MPS -> {
                val stride = WALK_STRIDE_BASE + WALK_STRIDE_GAIN * speed
                speed * 60.0 / stride
            }
            speed <= RUN_CADENCE_CAP_MPS ->
                RUN_CADENCE_AT_WALK + RUN_CADENCE_GAIN * (speed - WALK_MAX_MPS)
            else -> RUN_CADENCE_CAP
        }
        return Math.round(spm).toInt().coerceAtLeast(1)
    }

    fun saveRunType(t: Int) {
        runType = t
        ui.runType = t
        sp.edit().putInt("runType", t).apply()
    }

    fun saveMapKey(k: String) {
        sp.edit().putString("mapKey", k).apply()
        ui.mapKey = k
        if (k.isNotEmpty()) {
            try {
                MapsInitializer.updatePrivacyShow(applicationContext, true, true)
                MapsInitializer.updatePrivacyAgree(applicationContext, true)
                MapsInitializer.initialize(applicationContext)
                MapsInitializer.setApiKey(k)
            } catch (t: Throwable) {
                toast("高德初始化失败：$t")
            }
        }
        releaseMap()
        ui.mapEpoch = ui.mapEpoch + 1
        toast("已保存，返回跑步页可用")
    }

    fun saveSchool(srv: String, code: String, sid: String, sname: String) {
        session.server = Api27.normalizeServer(srv.trim())
        session.schoolCode = code.trim()
        session.schoolId = sid.trim()
        schoolName = sname.trim()
        savePrefs()
        syncUi()
        toast("已保存学校设置")
    }

    fun signingSha1(): String {
        return try {
            // minSdk 33：用 API 28+ 的 signingInfo（不再用已弃用的 GET_SIGNATURES / signatures）
            val pi = packageManager.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            val si = pi.signingInfo
            val cert = if (si != null && si.hasMultipleSigners()) si.apkContentsSigners[0]
                       else si!!.signingCertificateHistory[0]
            val md = MessageDigest.getInstance("SHA-1")
            md.update(cert.toByteArray())
            val d = md.digest()
            val sb = StringBuilder()
            for (i in d.indices) {
                if (i > 0) sb.append(':')
                sb.append(String.format("%02X", d[i]))
            }
            sb.toString()
        } catch (_: Throwable) {
            "未知"
        }
    }

    fun toast(s: String) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
    }

    companion object {
        /** 步行 / 跑步分界速度（m/s）。 */
        private const val WALK_MAX_MPS = 1.6
        /** 步行步长拟合（米）：L = WALK_STRIDE_BASE + WALK_STRIDE_GAIN × v（m/s）。 */
        private const val WALK_STRIDE_BASE = 0.40
        private const val WALK_STRIDE_GAIN = 0.155
        /** 跑步步频（步/分）：1.6 m/s 时 148，随速度线性上升，5.0 m/s 达到 180 后封顶。 */
        private const val RUN_CADENCE_AT_WALK = 148.0
        private const val RUN_CADENCE_GAIN = 9.4
        private const val RUN_CADENCE_CAP_MPS = 5.0
        private const val RUN_CADENCE_CAP = 180.0

        /** 检查更新：GitHub Releases 最新版本接口。 */
        private const val UPDATE_API = "https://api.github.com/repos/Master-in/Anti-tishineng/releases?per_page=30"
        /** 流式安装会话的结果广播（PackageInstaller commit 的 PendingIntent 回调）。 */
        private const val INSTALL_RESULT_ACTION = "com.runcraft.app.INSTALL_RESULT"

    }
}
