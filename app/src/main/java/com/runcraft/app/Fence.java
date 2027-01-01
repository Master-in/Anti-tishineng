package com.runcraft.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * 电子围栏（与原版 V3GeoFenceObserver 语义等价）：
 *  - 规则 map 的 geofence 字符串 = JSON 数组，每个元素是一个多边形，
 *    顶点为 {"lat":..., "lng":...}（原版取 umeng d.C="lat" / d.D="lng"）；
 *  - 任一多边形内 = 在围栏内；所有多边形都不在 = 已偏离；
 *  - 状态机同原版 j(z)：进入 → 恢复；离开 → 暂停。
 *
 * 原版用高德 GeoFenceClient（基于系统真实定位）。本 App 的位置源是模拟轨迹，
 * 因此用同样的多边形/状态语义在本地判定模拟位置。
 */
public final class Fence {

    public static class Polygon {
        public final List<LatLng> pts = new ArrayList<>();
    }

    public final List<Polygon> polys = new ArrayList<>();
    public boolean enabled = false;
    /** 原版 this.i：上一次是否在围栏外（初始 false，等同“在围栏内”）。 */
    public boolean outside = false;
    public String raw = "";

    public static Fence fromRule(JSONObject rule) {
        Fence f = new Fence();
        if (rule == null) {
            return f;
        }
        Object geo = rule.opt("geofence");
        if (geo == null) {
            return f;
        }
        try {
            JSONArray outer;
            if (geo instanceof String) {
                String s = ((String) geo).trim();
                f.raw = s;
                if (s.isEmpty() || "null".equals(s)) {
                    return f;
                }
                outer = new JSONArray(s);
            } else if (geo instanceof JSONArray) {
                outer = (JSONArray) geo;
                f.raw = outer.toString();
            } else {
                return f;
            }
            for (int i = 0; i < outer.length(); i++) {
                JSONArray arr = outer.optJSONArray(i);
                if (arr == null) {
                    continue;
                }
                Polygon p = new Polygon();
                for (int j = 0; j < arr.length(); j++) {
                    JSONObject o = arr.optJSONObject(j);
                    double lat;
                    double lng;
                    if (o != null) {
                        lat = num(o.opt("lat"));
                        lng = num(o.opt("lng"));
                    } else {
                        JSONArray pair = arr.optJSONArray(j);
                        if (pair == null || pair.length() < 2) {
                            continue;
                        }
                        lat = num(pair.opt(0));
                        lng = num(pair.opt(1));
                    }
                    if (Double.isNaN(lat) || Double.isNaN(lng)) {
                        continue;
                    }
                    p.pts.add(new LatLng(lat, lng));
                }
                if (p.pts.size() >= 3) {
                    f.polys.add(p);
                }
            }
        } catch (Throwable ignored) {
        }
        f.enabled = !f.polys.isEmpty();
        return f;
    }

    private static double num(Object v) {
        try {
            return Double.parseDouble(String.valueOf(v).trim());
        } catch (Throwable t) {
            return Double.NaN;
        }
    }

    /** 是否在任一围栏多边形内（射线法，经纬度按平面处理）。 */
    public boolean contains(LatLng p) {
        for (Polygon poly : polys) {
            if (inPolygon(p, poly.pts)) {
                return true;
            }
        }
        return false;
    }

    private static boolean inPolygon(LatLng p, List<LatLng> v) {
        boolean in = false;
        int n = v.size();
        for (int i = 0, j = n - 1; i < n; j = i++) {
            double xi = v.get(i).longitude;
            double yi = v.get(i).latitude;
            double xj = v.get(j).longitude;
            double yj = v.get(j).latitude;
            boolean cross = ((yi > p.latitude) != (yj > p.latitude));
            if (cross) {
                double dy = yj - yi;
                if (dy == 0) {
                    dy = 1e-12;
                }
                double x = (xj - xi) * (p.latitude - yi) / dy + xi;
                if (p.longitude < x) {
                    in = !in;
                }
            }
        }
        return in;
    }

    /**
     * 与被判定的点位同步状态机。返回 true 表示“进入/离开”发生了切换。
     *  - inside && outside  → 进入围栏：outside=false（恢复）
     *  - !inside && !outside → 离开围栏：outside=true（暂停）
     */
    public boolean update(LatLng p) {
        if (!enabled) {
            return false;
        }
        boolean inside = contains(p);
        if (inside && outside) {
            outside = false;
            return true;
        }
        if (!inside && !outside) {
            outside = true;
            return true;
        }
        return false;
    }
}
