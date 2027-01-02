package com.runcraft.app

import com.amap.api.interfaces.IAMap
import com.amap.api.interfaces.IMarker
import com.amap.api.interfaces.IPolyline
import com.amap.api.maps2d.AMap
import com.amap.api.maps2d.model.Marker
import com.amap.api.maps2d.model.Polyline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.lang.reflect.Proxy

/** 用 SDK 自带的委托接口统计调用，不创建 Android 窗口、位图或网络连接。 */
class RouteOverlayTest {
    private inline fun <reified T> fake(crossinline call: (String, Array<out Any?>?) -> Any?): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, args ->
            call(method.name, args)
        } as T

    private val events = mutableListOf<String>()
    private val angles = mutableListOf<Float>()
    private val backend = fake<IAMap> { name, _ ->
        events.add(name)
        when (name) {
            "addMarker" -> Marker(fake<IMarker> { action, args ->
                events.add("marker.$action")
                if (action == "setRotateAngle") angles.add(args!![0] as Float)
                if (action == "remove") true else null
            })
            "addPolyline" -> Polyline(fake<IPolyline> { action, _ ->
                events.add("line.$action")
                null
            })
            else -> error(name)
        }
    }
    private val map = AMap::class.java.getDeclaredConstructor(IAMap::class.java)
        .apply { isAccessible = true }.newInstance(backend)

    @Test fun arrowReusesIconAndMarkerForOneThousandUpdates() {
        var iconCalls = 0
        val arrow = PositionArrow(map) { iconCalls++; null }
        repeat(1000) { i ->
            assertNotNull(arrow.update(LatLng(30.0, 120.0 + i / 100000.0), 90f, false))
        }
        val last = LatLng(30.0, 120.0 + 999 / 100000.0)
        assertNull(arrow.update(last, 90f, false))
        assertNull(arrow.update(last, 180f, false))
        assertNull(arrow.update(last, 270f, false))
        assertNotNull(arrow.update(last, 0f, true))
        assertEquals(listOf(270f, 180f, 90f, 0f), angles)
        assertEquals(1, events.count { it == "addMarker" })
        assertEquals(999, events.count { it == "marker.setPosition" })
        assertEquals(0, events.count { it == "marker.setIcon" })
        arrow.remove()
        assertNotNull(arrow.update(last, 0f, false))
        assertEquals(1, iconCalls)
        assertEquals(2, events.count { it == "addMarker" })
    }

    @Test fun routeEditsOnlyChangeAffectedMarkers() {
        var iconCalls = 0
        val overlay = RouteOverlay(map, 4f) { iconCalls++; null }
        val nodes = mutableListOf(LatLng(30.0, 120.0), LatLng(30.1, 120.0))
        overlay.update(nodes)
        assertEquals(listOf("addMarker", "addMarker", "addPolyline"), events)
        events.clear()
        repeat(10) { overlay.update(nodes) }
        assertEquals(emptyList<String>(), events)
        nodes.add(LatLng(30.2, 120.0))
        overlay.update(nodes)
        nodes.removeAt(2)
        overlay.update(nodes)
        nodes[1] = LatLng(30.3, 120.0)
        overlay.update(nodes)
        assertEquals(listOf("addMarker", "line.setPoints", "marker.remove", "line.setPoints",
            "marker.setPosition", "line.setPoints"), events)
        assertEquals(1, iconCalls)
        events.clear()
        overlay.update(emptyList())
        assertEquals(listOf("marker.remove", "marker.remove", "line.remove"), events)
    }
}
