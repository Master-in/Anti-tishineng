package com.runcraft.app;

import java.util.ArrayList;
import java.util.List;

/** 地理计算与预设路线生成。 */
public final class GeoEngine {

    public static final double EARTH_R = 6371000.0;
    public static final double DEFAULT_LAT = 39.90870;
    public static final double DEFAULT_LNG = 116.39750;

    private GeoEngine() {
    }

    /** Haversine 球面距离，单位米。 */
    public static double distance(double lat1, double lng1, double lat2, double lng2) {
        double p1 = Math.toRadians(lat1);
        double p2 = Math.toRadians(lat2);
        double dp = Math.toRadians(lat2 - lat1);
        double dl = Math.toRadians(lng2 - lng1);
        double a = Math.sin(dp / 2) * Math.sin(dp / 2)
                + Math.cos(p1) * Math.cos(p2) * Math.sin(dl / 2) * Math.sin(dl / 2);
        return 2 * EARTH_R * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }

    public static double polylineLength(List<LatLng> pts) {
        if (pts == null || pts.size() < 2) {
            return 0;
        }
        double sum = 0;
        for (int i = 1; i < pts.size(); i++) {
            LatLng a = pts.get(i - 1);
            LatLng b = pts.get(i);
            sum += distance(a.latitude, a.longitude, b.latitude, b.longitude);
        }
        return sum;
    }

    /** 以 center 为原点，把平面偏移（米，x 向东、y 向北）换算为经纬度。 */
    public static LatLng fromMeters(double cLat, double cLng, double xEast, double yNorth) {
        double dLat = yNorth / 111320.0;
        double dLng = xEast / (111320.0 * Math.cos(Math.toRadians(cLat)));
        return new LatLng(cLat + dLat, cLng + dLng);
    }

    /** 标准 400 米田径跑道：两段 84.39 米直道 + 半径 36.5 米半圆，闭合环线。 */
    public static List<LatLng> ovalTrack(double cLat, double cLng) {
        final double halfStraight = 84.39 / 2.0;
        final double r = 36.5;
        List<LatLng> out = new ArrayList<>();
        // 右半圆：-90° → 90°
        for (int i = 0; i <= 16; i++) {
            double a = Math.toRadians(-90 + i * 180.0 / 16);
            out.add(fromMeters(cLat, cLng, halfStraight + r * Math.cos(a), r * Math.sin(a)));
        }
        // 北直道：右 → 左
        for (int i = 1; i <= 4; i++) {
            double x = halfStraight - (2 * halfStraight) * i / 4.0;
            out.add(fromMeters(cLat, cLng, x, r));
        }
        // 左半圆：90° → 270°
        for (int i = 0; i <= 16; i++) {
            double a = Math.toRadians(90 + i * 180.0 / 16);
            out.add(fromMeters(cLat, cLng, -halfStraight + r * Math.cos(a), r * Math.sin(a)));
        }
        // 南直道：左 → 右
        for (int i = 1; i <= 4; i++) {
            double x = -halfStraight + (2 * halfStraight) * i / 4.0;
            out.add(fromMeters(cLat, cLng, x, -r));
        }
        return out;
    }

    /** 矩形环线，周长 = 2*(width+height)。 */
    public static List<LatLng> rectangleLoop(double cLat, double cLng, double width, double height) {
        double hw = width / 2.0;
        double hh = height / 2.0;
        List<LatLng> out = new ArrayList<>();
        out.add(fromMeters(cLat, cLng, -hw, -hh));
        out.add(fromMeters(cLat, cLng, hw, -hh));
        out.add(fromMeters(cLat, cLng, hw, hh));
        out.add(fromMeters(cLat, cLng, -hw, hh));
        out.add(fromMeters(cLat, cLng, -hw, -hh));
        return out;
    }

    /** 折返路线：总距离 = 2 * oneWayMeters。 */
    public static List<LatLng> outAndBack(double cLat, double cLng, double oneWayMeters) {
        List<LatLng> out = new ArrayList<>();
        out.add(fromMeters(cLat, cLng, -oneWayMeters / 2.0, 0));
        out.add(fromMeters(cLat, cLng, oneWayMeters / 2.0, 0));
        out.add(fromMeters(cLat, cLng, -oneWayMeters / 2.0, 0));
        return out;
    }

    /** 路线质心（经纬度平均）。 */
    public static LatLng centroid(List<LatLng> pts) {
        if (pts == null || pts.isEmpty()) {
            return new LatLng(DEFAULT_LAT, DEFAULT_LNG);
        }
        double lat = 0;
        double lng = 0;
        for (LatLng p : pts) {
            lat += p.latitude;
            lng += p.longitude;
        }
        return new LatLng(lat / pts.size(), lng / pts.size());
    }

    /** 把 "lat,lng" 文本解析成路线（每行一个点，也支持分号分隔）。 */
    public static List<LatLng> parseText(String text) {
        List<LatLng> out = new ArrayList<>();
        if (text == null) {
            return out;
        }
        String[] lines = text.split("[\\n;]+");
        for (String line : lines) {
            String s = line.trim();
            if (s.isEmpty()) {
                continue;
            }
            String[] parts = s.split("[,，\\s]+");
            if (parts.length < 2) {
                throw new IllegalArgumentException("无法解析坐标行: " + s);
            }
            double lat = Double.parseDouble(parts[0]);
            double lng = Double.parseDouble(parts[1]);
            if (lat < -90 || lat > 90 || lng < -180 || lng > 180) {
                throw new IllegalArgumentException("坐标越界: " + s);
            }
            out.add(new LatLng(lat, lng));
        }
        return out;
    }

    public static String encodeRoute(List<LatLng> pts) {
        if (pts == null || pts.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (LatLng p : pts) {
            if (sb.length() > 0) {
                sb.append(';');
            }
            sb.append(p.latitude).append(',').append(p.longitude);
        }
        return sb.toString();
    }
}
