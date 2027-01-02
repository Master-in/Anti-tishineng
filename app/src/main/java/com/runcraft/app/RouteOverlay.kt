package com.runcraft.app

import com.amap.api.maps2d.AMap
import com.amap.api.maps2d.model.BitmapDescriptor
import com.amap.api.maps2d.model.BitmapDescriptorFactory
import com.amap.api.maps2d.model.LatLng as MapPoint
import com.amap.api.maps2d.model.Marker
import com.amap.api.maps2d.model.MarkerOptions
import com.amap.api.maps2d.model.Polyline
import com.amap.api.maps2d.model.PolylineOptions

/** 一个 MapView 对应一个实例。按节点序号复用标记，页面销毁后不跨地图持有 SDK 对象。 */
internal class RouteOverlay(
    private val map: AMap,
    private val lineWidth: Float,
    makeIcon: () -> BitmapDescriptor? = {
        BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_AZURE)
    },
) {
    private val icon by lazy(LazyThreadSafetyMode.NONE, makeIcon)
    private val markers = ArrayList<Marker>()
    private val points = ArrayList<MapPoint>()
    private var line: Polyline? = null

    fun update(nodes: List<LatLng>) {
        var changed = points.size != nodes.size
        while (markers.size > nodes.size) {
            markers.removeAt(markers.lastIndex).remove()
            points.removeAt(points.lastIndex)
        }
        for (i in nodes.indices) {
            val node = nodes[i]
            val old = points.getOrNull(i)
            if (old != null && old.latitude == node.latitude && old.longitude == node.longitude) continue
            changed = true
            val point = MapPoint(node.latitude, node.longitude)
            if (old == null) {
                val options = MarkerOptions().position(point).title((i + 1).toString())
                icon?.let { options.icon(it) }
                val marker = map.addMarker(options) ?: return
                markers.add(marker)
                points.add(point)
            } else {
                markers[i].position = point
                points[i] = point
            }
        }
        if (!changed && line != null) return
        if (points.size < 2) {
            line?.remove()
            line = null
        } else if (line == null) {
            line = map.addPolyline(PolylineOptions().addAll(points).width(lineWidth).color(0xFF3482FF.toInt()))
        } else {
            line?.setPoints(points.toList())
        }
    }
}

/** 与地图同生命周期。始终使用正北朝上的同一张图，方位变化只旋转标记。 */
internal class PositionArrow(private val map: AMap, makeIcon: () -> BitmapDescriptor?) {
    private val icon by lazy(LazyThreadSafetyMode.NONE, makeIcon)
    private var marker: Marker? = null
    private var lastPoint: MapPoint? = null
    private var rotation = Float.NaN

    fun remove() {
        marker?.remove()
        marker = null
        lastPoint = null
        rotation = Float.NaN
    }

    /** 仅在需要移动相机时返回新中心，避免重复计算相同位置的相机更新。 */
    fun update(position: LatLng, bearing: Float, recenter: Boolean): MapPoint? {
        val old = lastPoint
        val moved = old == null || old.latitude != position.latitude || old.longitude != position.longitude
        val point = if (moved) MapPoint(position.latitude, position.longitude) else old
        val current = marker
        val target = if (current == null) {
            val options = MarkerOptions().position(point).anchor(0.5f, 0.5f).zIndex(1f).title("当前位置")
            icon?.let { options.icon(it) }
            map.addMarker(options)?.also { marker = it } ?: return null
        } else {
            if (moved) current.position = point
            current
        }
        lastPoint = point
        // 方位角顺时针为正，高德 2D 标记则逆时针为正。
        val angle = (360f - bearing) % 360f
        if (rotation != angle) {
            target.setRotateAngle(angle)
            rotation = angle
        }
        return if (moved || recenter) point else null
    }
}
