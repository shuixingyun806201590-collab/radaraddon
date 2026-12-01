package com.yourname.radaraddon.turret;

/** Create's positive X/Z rotation, independent of whether the bearing faces left or right. Pure geometry. */
public final class TurretElevationAim {
    private TurretElevationAim() {}
    public static double angle(double fx,double fy,double fz,double tx,double ty,double tz,boolean xAxis) {
        double cross=xAxis?fy*tz-fz*ty:fx*ty-fy*tx;
        double dot=xAxis?fy*ty+fz*tz:fx*tx+fy*ty;
        return Math.max(-85,Math.min(85,Math.toDegrees(Math.atan2(cross,dot))));
    }
}
