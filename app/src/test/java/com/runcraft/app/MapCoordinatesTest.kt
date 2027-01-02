package com.runcraft.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MapCoordinatesTest {
    @Test fun gpsFixIsConvertedToMapCoordinatesExactlyOnce() {
        // 北京附近的 WGS-84 测试点；未转换、经纬颠倒、重复偏移都会超出容差。
        val point = requireNotNull(gpsToMapPoint(39.908823, 116.397470))
        assertEquals(39.91023, point.latitude, 0.0003)
        assertEquals(116.40371, point.longitude, 0.0003)
    }

    @Test fun rejectsInvalidFixes() {
        assertNull(gpsToMapPoint(Double.NaN, 116.0))
        assertNull(gpsToMapPoint(91.0, 116.0))
        assertNull(gpsToMapPoint(40.0, -181.0))
    }

    @Test fun savedMapCoordinatesRoundTripWithoutApplyingGpsOffset() {
        val saved = "39.91023,116.40371;39.91111,116.40555"
        val points = MapActivity.parseNodes(MapActivity.encodeNodes(MapActivity.parseNodes(saved)))
        assertEquals(2, points.size)
        assertEquals(39.91023, points.first().latitude, 0.000001)
        assertEquals(116.40555, points.last().longitude, 0.000001)
    }
}
