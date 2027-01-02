package com.runcraft.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import com.amap.api.maps2d.CoordinateConverter
import com.amap.api.maps2d.model.LatLng as MapPoint

/** 仅用于空白地图初始居中。请求、取消和回调都在主线程上串行处理。 */
internal class InitialMapLocation {
    private val main = Handler(Looper.getMainLooper())
    private var pending: CancellationSignal? = null
    private val timeout = Runnable { cancel() }

    fun start(context: Context, onFix: (MapPoint) -> Unit) {
        if (pending != null) return
        if (context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return
        val manager = context.getSystemService(LocationManager::class.java) ?: return
        val provider = listOf(LocationManager.FUSED_PROVIDER, LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .firstOrNull { manager.hasProvider(it) && manager.isProviderEnabled(it) } ?: return
        val request = CancellationSignal()
        pending = request
        try {
            main.postDelayed(timeout, 30_000L)
            manager.getCurrentLocation(provider, request, context.mainExecutor) { location ->
                if (pending !== request) return@getCurrentLocation
                pending = null
                main.removeCallbacks(timeout)
                if (location == null) return@getCurrentLocation
                // 仅系统位置来自 WGS-84；节点、围栏和历史路线本身就是地图坐标。
                gpsToMapPoint(location.latitude, location.longitude)?.let(onFix)
            }
        } catch (e: Exception) {
            cancel()
            throw e
        }
    }

    fun cancel() {
        val current = pending ?: return
        pending = null
        main.removeCallbacks(timeout)
        current.cancel()
    }
}

internal fun gpsToMapPoint(latitude: Double, longitude: Double): MapPoint? {
    if (latitude !in -90.0..90.0 || longitude !in -180.0..180.0) return null
    return CoordinateConverter().from(CoordinateConverter.CoordType.GPS)
        .coord(MapPoint(latitude, longitude)).convert()
}
