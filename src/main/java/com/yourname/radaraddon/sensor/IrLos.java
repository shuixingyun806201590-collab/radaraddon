package com.yourname.radaraddon.sensor;

/** Shared occlusion index for IR seekers (very low resolution heightmap walk). */
public final class IrLos {
    private IrLos() {}

    public static boolean clear(SensorSnapshot snap, double ox, double oy, double oz,
                                double tx, double ty, double tz) {
        if (snap == null || snap.terrain == null) return true;
        RadarQuery q = new RadarQuery();
        q.ox = ox;
        q.oy = oy;
        q.oz = oz;
        q.seaLevel = snap.seaLevel;
        return !RadarKernel.terrainBlocks(snap, q, tx, ty, tz);
    }
}
