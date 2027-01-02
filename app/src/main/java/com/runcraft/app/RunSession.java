package com.runcraft.app;

import java.util.ArrayList;
import java.util.List;

/**
 * 实时模拟运动会话（节点直线版）：
 *  - 从节点 0 出发，沿节点间直线逐段推进，直到最后一个节点后自动结束；
 *  - 每秒一个采样点，速度可在运行中调整（0–10 m/s）；
 *  - 到达最后一个节点时回调 onAutoFinish()（由界面触发结束并提交）。
 */
public final class RunSession {

    public interface Listener {
        void onAutoFinish();
    }

    private final List<LatLng> nodes;
    private final int runType;
    private Listener listener;

    public final long startTime;
    public int cadence;
    private double speedMps;
    private final java.util.Random rnd = new java.util.Random();
    private double curSpeed = 3.0;
    private double curCadence = 170.0;
    /** 跑步时速度围绕设定值波动的幅度：±10%。 */
    private static final double SPEED_SWING = 0.10;
    /** 每秒速度倍率随机游走的最大步长（±3%，相邻两秒速度变化不超过 3%）。 */
    private static final double SPEED_WALK_STEP = 0.06;
    /** 当前速度相对设定值的倍率，始终保持在 [1-SPEED_SWING, 1+SPEED_SWING] 内。 */
    private double speedFactor = 1.0;

    public int seg;
    public double segDist;
    public double distanceMeters;
    public int elapsedSec;
    public boolean paused;
    public boolean active;
    /** 围栏暂停：位置继续沿轨迹前进，但不计有效时长、不产有效点、不计步（回到围栏内自动恢复）。 */
    public boolean fencePaused = false;

    public final List<TrackEngine.TrackPoint> points = new ArrayList<>();
    public final List<Integer> steps = new ArrayList<>();
    private double stepAcc;
    private double cumSteps;

    public RunSession(List<LatLng> nodes, double speedMps, int cadence, int runType, long startTime) {
        if (nodes == null || nodes.size() < 2) {
            throw new IllegalArgumentException("至少需要 2 个节点");
        }
        this.nodes = new ArrayList<>(nodes);
        this.speedMps = Math.max(0, Math.min(10.0, speedMps));
        this.cadence = cadence;
        this.runType = runType;
        this.startTime = startTime;
    }

    public void setListener(Listener l) {
        this.listener = l;
    }

    public void setSpeed(double v) {
        this.speedMps = Math.max(0.0, Math.min(10.0, v));
    }

    /** 运行中切换速度：基准步频同步更新并立刻生效（不用等每 20 秒一次的步频起伏节拍）。 */
    public void setCadence(int c) {
        this.cadence = c;
        this.curCadence = c;
    }

    public double speed() {
        return speedMps;
    }

    /** 实时累计步数（与上传 stepNumbers 同源：cumSteps 每秒按当前步频/60 累加）。 */
    public int totalSteps() {
        return (int) Math.round(cumSteps);
    }

    public void setFencePaused(boolean p) {
        this.fencePaused = p;
    }

    public void begin() {
        active = true;
        paused = false;
        seg = 0;
        segDist = 0;
        distanceMeters = 0;
        elapsedSec = 0;
        stepAcc = 0;
        cumSteps = 0;
        speedFactor = 1.0;
        curSpeed = speedMps;
        curCadence = cadence;
        points.clear();
        steps.clear();
    }

    /** 每秒调用一次。围栏暂停期间位置继续前进，但不计有效时长、不产有效点、不计步。 */
    public void tick() {
        if (!active || paused) {
            return;
        }
        // 自然速度：全程在设定速度的 ±10% 之间平滑随机游走（每秒最多变 ±3%，到边界折返）
        speedFactor += (rnd.nextDouble() * 2.0 - 1.0) * SPEED_WALK_STEP;
        if (speedFactor > 1.0 + SPEED_SWING) {
            speedFactor = 1.0 + SPEED_SWING - (speedFactor - (1.0 + SPEED_SWING));
        } else if (speedFactor < 1.0 - SPEED_SWING) {
            speedFactor = 1.0 - SPEED_SWING + ((1.0 - SPEED_SWING) - speedFactor);
        }
        speedFactor = Math.max(1.0 - SPEED_SWING, Math.min(1.0 + SPEED_SWING, speedFactor));
        curSpeed = Math.max(0.3, Math.min(4.5, speedMps * speedFactor));
        double move = curSpeed;
        double moved = 0;
        boolean reached = false;
        while (move > 0 && seg < nodes.size() - 1) {
            double segLen = GeoEngine.distance(nodes.get(seg).latitude, nodes.get(seg).longitude,
                    nodes.get(seg + 1).latitude, nodes.get(seg + 1).longitude);
            double left = segLen - segDist;
            if (move < left) {
                segDist += move;
                moved += move;
                move = 0;
            } else {
                move -= left;
                moved += Math.max(0, left);
                seg++;
                segDist = 0;
                if (seg == nodes.size() - 1) {
                    reached = true;
                    break;
                }
            }
        }
        if (!fencePaused) {
            elapsedSec++;
            distanceMeters += moved;
            // 每 20 秒换一档步频（约设定步频的 94%~106%），让每分钟步数自然起伏
            if (elapsedSec % 20 == 0) {
                curCadence = cadence * (0.94 + rnd.nextDouble() * 0.12);
            }
            stepAcc += curCadence / 60.0;
            cumSteps += curCadence / 60.0;
            // 与原版一致：开始后前几秒没有有效定位点，第一个点出现在 c=3（合格记录首点 c=3）
            if (elapsedSec >= 1) {
                // 原版定位回调约 1.24 点/秒：约 24% 的秒内会多一个“同一 c、较早 t”的点
                if (elapsedSec > 1 && rnd.nextDouble() < 0.24) {
                    emitMidPoint();
                }
                emitPoint();
            }
            if (elapsedSec % 60 == 0) {
                steps.add((int) Math.round(stepAcc));
                stepAcc = 0;
            }
        }
        if (reached) {
            finish();
            if (listener != null) {
                listener.onAutoFinish();
            }
        }
    }

    /** 结束并补齐最后一分钟步数。 */
    public void finish() {
        if (active) {
            // 对齐原版合格记录：最后一个轨迹点 i=true
            if (!points.isEmpty()) {
                points.get(points.size() - 1).puase = true;
            }
            int rem = elapsedSec % 60;
            if (rem > 0) {
                steps.add((int) Math.round(stepAcc));
                stepAcc = 0;
            } else if (steps.isEmpty()) {
                steps.add((int) Math.round(stepAcc));
            }
        }
        active = false;
    }

    public LatLng position() {
        int n = nodes.size();
        if (seg >= n - 1) {
            return nodes.get(n - 1);
        }
        LatLng a = nodes.get(seg);
        LatLng b = nodes.get(seg + 1);
        double segLen = GeoEngine.distance(a.latitude, a.longitude, b.latitude, b.longitude);
        double f = segLen <= 0 ? 0 : Math.max(0, Math.min(1, segDist / segLen));
        return new LatLng(a.latitude + (b.latitude - a.latitude) * f,
                a.longitude + (b.longitude - a.longitude) * f);
    }

    private void emitPoint() {
        LatLng p0 = position();
        TrackEngine.TrackPoint p = new TrackEngine.TrackPoint();
        // 约 ±0.5 m 的 GPS 漂移（减小抖动，避免点间距离算出的速度虚高）
        double nLat = (rnd.nextDouble() - 0.5) * 0.2 / 111320.0;
        double nLng = (rnd.nextDouble() - 0.5) * 0.2 / (111320.0 * Math.cos(Math.toRadians(p0.latitude)));
        p.latitude = p0.latitude + nLat;
        p.longitude = p0.longitude + nLng;
        p.countTime = elapsedSec;
        p.time = startTime + elapsedSec * 1000L;
        p.locationType = TrackEngine.LOCATION_TYPE_GPS;
        p.puase = false;
        if (!points.isEmpty()) {
            TrackEngine.TrackPoint prev = points.get(points.size() - 1);
            double dist = GeoEngine.distance(prev.latitude, prev.longitude, p.latitude, p.longitude);
            double dt = (p.time - prev.time) / 1000.0;
            // 原版 yw0.a.D：s = 两点直线距离 / 时间差（秒）；时间差为 0 时直接取距离
            p.speed = (float) (dt == 0.0 ? dist : dist / dt);
        } else {
            p.speed = (float) curSpeed;
        }
        p.steps = (int) Math.round(cumSteps);
        points.add(p);
    }

    /** 同一秒内的补充定位点：c 不变、t 落在上一主点与本秒主点之间（对齐原版约 1.24 点/秒的粒度）。 */
    private void emitMidPoint() {
        if (points.isEmpty()) {
            return;
        }
        TrackEngine.TrackPoint prev = points.get(points.size() - 1);
        long curT = startTime + elapsedSec * 1000L;
        if (curT - prev.time < 250) {
            return;
        }
        double frac = 0.3 + rnd.nextDouble() * 0.5;
        long t = prev.time + (long) ((curT - prev.time) * frac);
        LatLng end = position();
        double lat = prev.latitude + (end.latitude - prev.latitude) * frac;
        double lng = prev.longitude + (end.longitude - prev.longitude) * frac;
        double nLat = (rnd.nextDouble() - 0.5) * 0.2 / 111320.0;
        double nLng = (rnd.nextDouble() - 0.5) * 0.2 / (111320.0 * Math.cos(Math.toRadians(lat)));
        TrackEngine.TrackPoint p = new TrackEngine.TrackPoint();
        p.latitude = lat + nLat;
        p.longitude = lng + nLng;
        p.countTime = elapsedSec;
        p.time = t;
        p.locationType = TrackEngine.LOCATION_TYPE_GPS;
        p.puase = false;
        double dist = GeoEngine.distance(prev.latitude, prev.longitude, p.latitude, p.longitude);
        double dt = (p.time - prev.time) / 1000.0;
        p.speed = (float) (dt == 0.0 ? dist : dist / dt);
        p.steps = (int) Math.round(cumSteps);
        points.add(p);
    }

    public TrackEngine.Result snapshot() {
        TrackEngine.Result r = new TrackEngine.Result();
        r.points = new ArrayList<>(points);
        r.steps = new ArrayList<>(steps);
        r.distanceMeters = distanceMeters;
        r.durationSec = elapsedSec;
        r.startTime = startTime;
        r.endTime = startTime + elapsedSec * 1000L;
        r.speedMps = elapsedSec > 0 ? distanceMeters / elapsedSec : speedMps;
        r.cadence = cadence;
        return r;
    }

    public int runType() {
        return runType;
    }
}
