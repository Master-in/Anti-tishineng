package com.runcraft.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * 根据“路线折线 + 目标速度 + 步频”生成与体适能 2.0.26 上传接口一致的跑步记录。
 * 字段格式对照反编译结果：
 *   LatLngTimeSpeed -> {countTime, latitude, locationType, longitude, puase, speed, time}
 *   stepNumbers     -> 每分钟步数数组
 *   formatSportTime -> HH:MM:SS
 *   formatSportRange-> 公里数，3 位小数向下截断
 *   avgspeed        -> 平均速度 km/h，2 位小数
 *   speed           -> 配速 mm'ss"
 */
public final class TrackEngine {

    public static final int LOCATION_TYPE_GPS = 1;

    private TrackEngine() {
    }

    public static class TrackPoint {
        public long countTime;
        public double latitude;
        public double longitude;
        public int locationType;
        public boolean puase;
        public float speed;
        public long time;
        public int steps;
    }

    public static class Result {
        public List<TrackPoint> points = new ArrayList<>();
        public List<Integer> steps = new ArrayList<>();
        public double distanceMeters;
        public long durationSec;
        public long startTime;
        public long endTime;
        public double speedMps;
        public int cadence;
    }

    public static Result build(List<LatLng> route, double speedMps, int cadence,
                               long startTime, boolean jitter) {
        if (route == null || route.size() < 2) {
            throw new IllegalArgumentException("路线至少需要 2 个节点");
        }
        double total = GeoEngine.polylineLength(route);
        if (total < 20) {
            throw new IllegalArgumentException("路线太短（至少 20 米）");
        }
        if (speedMps < 0.5 || speedMps > 15.0) {
            throw new IllegalArgumentException("速度超出合理范围（0.5-15 m/s）");
        }
        long duration = Math.max(1L, Math.round(total / speedMps));

        int n = route.size();
        double[] cum = new double[n];
        for (int i = 1; i < n; i++) {
            LatLng a = route.get(i - 1);
            LatLng b = route.get(i);
            cum[i] = cum[i - 1] + GeoEngine.distance(a.latitude, a.longitude, b.latitude, b.longitude);
        }
        double denom = cum[n - 1] <= 0 ? 1 : cum[n - 1];
        Random rnd = new Random(startTime);

        Result r = new Result();
        r.distanceMeters = total;
        r.durationSec = duration;
        r.startTime = startTime;
        r.endTime = startTime + duration * 1000L;
        r.speedMps = total / duration;
        r.cadence = cadence;

        for (long t = 0; t <= duration; t++) {
            double s = denom * t / (double) duration;
            int seg = 0;
            while (seg < n - 2 && cum[seg + 1] < s) {
                seg++;
            }
            double segLen = cum[seg + 1] - cum[seg];
            double f = segLen <= 0 ? 0 : (s - cum[seg]) / segLen;
            f = Math.max(0, Math.min(1, f));
            LatLng a = route.get(seg);
            LatLng b = route.get(seg + 1);
            double lat = a.latitude + (b.latitude - a.latitude) * f;
            double lng = a.longitude + (b.longitude - a.longitude) * f;
            if (jitter) {
                // 约 ±0.4 m 的 GPS 抖动
                double dLat = (rnd.nextDouble() - 0.5) * 0.8 / 111320.0;
                double dLng = (rnd.nextDouble() - 0.5) * 0.8
                        / (111320.0 * Math.cos(Math.toRadians(lat)));
                lat += dLat;
                lng += dLng;
            }
            TrackPoint p = new TrackPoint();
            p.countTime = t;
            p.latitude = lat;
            p.longitude = lng;
            p.locationType = LOCATION_TYPE_GPS;
            p.puase = false;
            p.speed = (float) (total / duration);
            p.time = startTime + t * 1000L;
            r.points.add(p);
        }

        int buckets = (int) ((duration + 59) / 60);
        for (int i = 0; i < buckets; i++) {
            long sec = Math.min(60L, duration - i * 60L);
            int step = (int) Math.round(cadence * (sec / 60.0));
            r.steps.add(step);
        }
        return r;
    }

    /** 轨迹点 JSON，字段名/类型对齐 fastjson 序列化 LatLngTimeSpeed 的结果。 */
    public static String pointsJson(List<TrackPoint> pts) {
        JSONArray arr = new JSONArray();
        try {
            for (TrackPoint p : pts) {
                JSONObject o = new JSONObject();
                // 原版 com.bxkj.student.v2.common.data.PointData 的 Gson 字段名（单字母）
                o.put("a", p.latitude);
                o.put("o", p.longitude);
                o.put("t", p.time);
                o.put("s", Math.round(p.speed * 100.0) / 100.0);
                o.put("i", p.puase);
                o.put("l", p.locationType);
                o.put("c", p.countTime);
                o.put("e", p.steps);
                arr.put(o);
            }
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        return arr.toString();
    }

    public static String stepsJson(List<Integer> steps) {
        JSONArray arr = new JSONArray();
        for (Integer s : steps) {
            arr.put(s == null ? 0 : s);
        }
        return arr.toString();
    }

    public static String formatSportTime(long sec) {
        long h = sec / 3600;
        long m = (sec % 3600) / 60;
        long s = sec % 60;
        return String.format(Locale.US, "%02d:%02d:%02d", h, m, s);
    }

    /** kk0.a.b(distance/1000)：DecimalFormat("0.000")，RoundingMode.FLOOR。 */
    public static String formatSportRange(double meters) {
        DecimalFormat df = new DecimalFormat("0.000", DecimalFormatSymbols.getInstance(Locale.US));
        df.setRoundingMode(RoundingMode.FLOOR);
        return df.format(meters / 1000.0);
    }

    /** fe1.a(distance, countTime)：km/h，DecimalFormat("0.00")。 */
    public static String avgSpeed(double meters, long sec) {
        if (sec <= 0) {
            return "0.00";
        }
        double kmh = (meters / 1000.0) / (sec / 3600.0);
        DecimalFormat df = new DecimalFormat("0.00", DecimalFormatSymbols.getInstance(Locale.US));
        return df.format(kmh);
    }

    /** fe1.b(distance, countTime)：配速 mm'ss"。 */
    public static String paceSpeed(double meters, long sec) {
        double km = Math.round((meters / 1000.0) * 100.0) / 100.0;
        long i = km > 0 ? (long) (sec / km) : 0;
        long mm = (i % 3600) / 60;
        long ss = i % 60;
        return String.format(Locale.US, "%02d'%02d\"", mm, ss);
    }

    /** 界面上展示配速用（由 m/s 计算 mm'ss"/km）。 */
    public static String paceText(double speedMps) {
        if (speedMps <= 0) {
            return "--'--\"";
        }
        long spk = Math.round(1000.0 / speedMps);
        return String.format(Locale.US, "%d'%02d\"", spk / 60, spk % 60);
    }
}
