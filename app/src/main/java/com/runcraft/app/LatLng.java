package com.runcraft.app;

/** 经纬度节点（WGS84 / GCJ-02 与底图无关，仅存储坐标对）。 */
public class LatLng {
    public double latitude;
    public double longitude;

    public LatLng(double latitude, double longitude) {
        this.latitude = latitude;
        this.longitude = longitude;
    }
}
