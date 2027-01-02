package com.runcraft.app

import android.Manifest
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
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
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Surface
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.icon.symbol.Undo
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.Locale

/**
 * 全屏地图选点（Compose + Miuix 界面）：
 *  - 屏幕正中固定一根针，针尖即地图中心；
 *  - 底部「撤回」（Miuix Undo 图标）删除上一个节点，「✓」（Miuix Ok 图标）在针尖处生成节点；
 *  - 节点按生成顺序连线，并用蓝色多边形圈出服务器下发的电子围栏（geofence）。
 */
class MapActivity : ComponentActivity() {

    private lateinit var sp: SharedPreferences
    private var mapView: MapView? = null
    private var aMap: AMap? = null
    private var locClient: AMapLocationClient? = null
    private var firstFix = true

    private val nodes = ArrayList<LatLng>()
    private val markers = ArrayList<Marker>()
    private var polyline: Polyline? = null
    private val fencePolys = ArrayList<Polygon>()

    private var countText by mutableStateOf("")

    @Suppress("DEPRECATION")   // statusBarColor 在 compileSdk 37 已标记废弃；targetSdk 33 下仍生效，后续再迁 edge-to-edge
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sp = getSharedPreferences("rc3", MODE_PRIVATE)
        val key = sp.getString("mapKey", "")?.trim() ?: ""
        if (key.isEmpty()) {
            Toast.makeText(this, "请先在「设置」中填写高德 Key", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        nodes.clear()
        nodes.addAll(MapActivity.parseNodes(sp.getString("nodes", "") ?: ""))
        countText = countLabel()

        setContent {
            HarmonyMiuixTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxSize()) {
                        AndroidView(factory = { createMapView() }, modifier = Modifier.fillMaxSize())
                        PinOverlay(Modifier.fillMaxSize())

                        // 顶部：Miuix 返回按钮 + 节点数
                        Row(
                            Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                onClick = { finish() },
                                shape = RoundedCornerShape(22.dp),
                                contentColor = MiuixTheme.colorScheme.primary,
                            ) {
                                Row(
                                    Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = MiuixIcons.Symbol.Back.toImageVector(),
                                        contentDescription = null,
                                    )
                                    Spacer(Modifier.width(2.dp))
                                    Text(text = "返回", style = MiuixTheme.textStyles.button)
                                }
                            }
                            Spacer(Modifier.weight(1f))
                            Surface(shape = RoundedCornerShape(20.dp)) {
                                Text(
                                    text = countText,
                                    style = MiuixTheme.textStyles.body2,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                )
                            }
                        }

                        // 底部：撤回（Undo 箭头） / 打勾（Ok）
                        Row(
                            Modifier
                                .align(Alignment.BottomEnd)
                                .padding(horizontal = 16.dp, vertical = 24.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Button(
                                onClick = { undo() },
                                modifier = Modifier.size(52.dp),
                                cornerRadius = 26.dp,
                                minWidth = 52.dp,
                                minHeight = 52.dp,
                                insideMargin = PaddingValues(0.dp),
                            ) {
                                Icon(
                                    imageVector = MiuixIcons.Symbol.Undo.toImageVector(),
                                    contentDescription = "撤回",
                                )
                            }
                            Button(
                                onClick = { addNodeAtCenter() },
                                modifier = Modifier.size(52.dp),
                                cornerRadius = 26.dp,
                                minWidth = 52.dp,
                                minHeight = 52.dp,
                                insideMargin = PaddingValues(0.dp),
                                colors = ButtonDefaults.buttonColors(
                                    color = MiuixTheme.colorScheme.primary,
                                    contentColor = MiuixTheme.colorScheme.onPrimary,
                                ),
                            ) {
                                Icon(
                                    imageVector = MiuixIcons.Symbol.Ok.toImageVector(),
                                    contentDescription = "添加节点",
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    private fun countLabel(): String =
        if (nodes.isEmpty()) {
            "移动地图，把针尖对准位置后点 ✓"
        } else {
            "已选 " + nodes.size + " 个节点 · " +
                String.format(Locale.US, "%.0f m", GeoEngine.polylineLength(nodes))
        }

    private fun createMapView(): MapView {
        val key = sp.getString("mapKey", "")?.trim() ?: ""
        try {
            MapsInitializer.updatePrivacyShow(applicationContext, true, true)
            MapsInitializer.updatePrivacyAgree(applicationContext, true)
            MapsInitializer.initialize(applicationContext)
            MapsInitializer.setApiKey(key)
        } catch (_: Throwable) {
        }
        val mv = MapView(this)
        mv.onCreate(null)
        mapView = mv
        val am = mv.map
        aMap = am
        am.uiSettings.setZoomControlsEnabled(false)
        am.uiSettings.setRotateGesturesEnabled(false)
        am.uiSettings.setTiltGesturesEnabled(false)
        am.uiSettings.setMyLocationButtonEnabled(false)
        am.setOnMapLoadedListener { refresh() }

        var lat = GeoEngine.DEFAULT_LAT
        var lng = GeoEngine.DEFAULT_LNG
        if (nodes.isNotEmpty()) {
            lat = nodes[0].latitude
            lng = nodes[0].longitude
        }
        am.moveCamera(CameraUpdateFactory.newLatLngZoom(GlLatLng(lat, lng), 17f))

        refresh()
        requestLocate()
        return mv
    }

    /** 定位权限请求结果（Activity Result API，替代已弃用的 onRequestPermissionsResult）。 */
    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants[Manifest.permission.ACCESS_FINE_LOCATION] == true) {
            startLocate()
        } else {
            Toast.makeText(this, "未授予定位权限，无法以 GPS 位置为初始中心", Toast.LENGTH_LONG).show()
        }
    }

    private fun requestLocate() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            locationPermissionLauncher.launch(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            )
            return
        }
        startLocate()
    }

    private fun startLocate() {
        if (!firstFix) return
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
                if (loc == null || loc.errorCode != 0) return@setLocationListener
                if (!firstFix) return@setLocationListener
                firstFix = false
                runOnUiThread {
                    if (isFinishing || aMap == null) return@runOnUiThread
                    // 有轨迹时保持轨迹视野（节点 + 蓝色围栏都在那里）；空白地图才用 GPS 位置
                    if (nodes.isEmpty()) {
                        aMap?.moveCamera(
                            CameraUpdateFactory.newLatLngZoom(GlLatLng(loc.latitude, loc.longitude), 17f)
                        )
                    }
                }
            }
            c.startLocation()
            locClient = c
        } catch (t: Throwable) {
            Toast.makeText(this, "定位启动失败：$t", Toast.LENGTH_LONG).show()
        }
    }

    private fun addNodeAtCenter() {
        val am = aMap ?: return
        val c = am.cameraPosition.target ?: return
        nodes.add(LatLng(c.latitude, c.longitude))
        saveNodes()
        refresh()
    }

    private fun undo() {
        if (nodes.isNotEmpty()) {
            nodes.removeAt(nodes.size - 1)
            saveNodes()
            refresh()
        }
    }

    private fun saveNodes() {
        sp.edit().putString("nodes", encodeNodes(nodes)).apply()
    }

    private fun refresh() {
        val am = aMap ?: return
        for (m in markers) m.remove()
        markers.clear()
        polyline?.remove()
        polyline = null

        val po = PolylineOptions()
        for (i in nodes.indices) {
            val p = nodes[i]
            val gl = GlLatLng(p.latitude, p.longitude)
            po.add(gl)
            markers.add(
                am.addMarker(
                    MarkerOptions().position(gl).title((i + 1).toString())
                        .icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_AZURE))
                )
            )
        }
        if (nodes.isNotEmpty()) {
            po.width(dp(4).toFloat()).color(0xFF3482FF.toInt())
            polyline = am.addPolyline(po)
        }
        countText = countLabel()
        drawFence(am)
    }

    /** 蓝色多边形：电子围栏（来自服务器 getSetting 的 geofence，已存 prefs）。 */
    private fun drawFence(am: AMap) {
        for (p in fencePolys) {
            try {
                p.remove()
            } catch (_: Throwable) {
            }
        }
        fencePolys.clear()
        val geo = sp.getString("geofence", "") ?: ""
        if (geo.isEmpty() || geo == "null") return
        try {
            val f = Fence.fromRule(JSONObject().put("geofence", geo))
            for (poly in f.polys) {
                val pts = ArrayList<GlLatLng>()
                for (q in poly.pts) pts.add(GlLatLng(q.latitude, q.longitude))
                if (pts.size < 3) continue
                val po = PolygonOptions().addAll(pts)
                    .strokeWidth(dp(4).toFloat())
                    .strokeColor(0xFF1E88E5.toInt())
                    .fillColor(0x331E88E5)
                try {
                    fencePolys.add(am.addPolygon(po))
                } catch (_: Throwable) {
                }
            }
        } catch (_: Throwable) {
        }
    }

    override fun onResume() {
        super.onResume()
        mapView?.onResume()
    }

    override fun onPause() {
        super.onPause()
        mapView?.onPause()
    }

    override fun onDestroy() {
        locClient?.stopLocation()
        locClient?.onDestroy()
        locClient = null
        try {
            mapView?.onDestroy()
        } catch (_: Throwable) {
        }
        mapView = null
        super.onDestroy()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    companion object {

        @JvmStatic
        fun parseNodes(s: String?): List<LatLng> {
            val out = ArrayList<LatLng>()
            if (s.isNullOrEmpty()) return out
            for (seg in s.split(";")) {
                val ll = seg.split(",")
                if (ll.size == 2) {
                    try {
                        out.add(LatLng(ll[0].trim().toDouble(), ll[1].trim().toDouble()))
                    } catch (_: Exception) {
                    }
                }
            }
            return out
        }

        @JvmStatic
        fun encodeNodes(list: List<LatLng>): String {
            val sb = StringBuilder()
            for (p in list) {
                if (sb.isNotEmpty()) sb.append(';')
                sb.append(p.latitude).append(',').append(p.longitude)
            }
            return sb.toString()
        }
    }
}

/** 屏幕中央的大头针，针尖恰好落在屏幕中心。 */
@Composable
private fun PinOverlay(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val r = 9.dp.toPx()
        val h = 30.dp.toPx()
        val blue = Color(0xFF3482FF)
        val path = Path().apply {
            moveTo(cx, cy)
            lineTo(cx - r, cy - h)
            lineTo(cx + r, cy - h)
            close()
        }
        drawPath(path, blue)
        drawCircle(blue, radius = r * 1.15f, center = Offset(cx, cy - h - r * 0.2f))
        drawCircle(Color.White, radius = r * 0.45f, center = Offset(cx, cy - h - r * 0.2f))
        drawCircle(blue, radius = r * 0.35f, center = Offset(cx, cy))
    }
}
