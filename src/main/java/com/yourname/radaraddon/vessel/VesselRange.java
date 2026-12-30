package com.yourname.radaraddon.vessel;

public final class VesselRange {
    public static final int MAX=2500, RELEASE=2650, WARM=180, NEAR=600;
    public static final double FAST=5;
    public static final int BAND=MAX*MAX+1;
    private VesselRange() {}

    /** Squared distance breaks ties without crossing a priority band. */
    public static double priority(double d2,boolean fast) {
        if(!fast && d2<WARM*WARM)return 4*BAND+d2;
        boolean near=d2<=NEAR*NEAR;
        return (fast?(near?0:2):(near?1:3))*BAND+d2;
    }

    public static int switchDistance(int effectiveRenderDistanceChunks) {
        return Math.min(360,Math.max(8,effectiveRenderDistanceChunks*16-24));
    }
    /** Called only when a root buffer is ready. An absent real hull needs no distance test at the near end. */
    public static boolean proxy(boolean was,double distance,boolean realReady,int switchDistance,int maxDistance) {
        if (!(distance>=0 && distance<=Math.min(MAX,maxDistance))) return false;
        return !realReady || distance>=(was?Math.max(4,switchDistance-16):switchDistance);
    }
    public static boolean expired(long now,long lastLeaseMs,boolean locallyKnown) {
        return !locallyKnown && now-lastLeaseMs>8000;
    }
    public static boolean renewed(long id,long[] active) {
        for (long present:active) if (present==id) return true;
        return false;
    }
    public static boolean active(boolean was, double distance, int quality, int start, int end) {
        return quality > 0 && distance <= Math.min(MAX,end) && (was ? distance >= Math.max(64,start-48) : distance > start);
    }
    public static int step(double distance, int quality, int start) {
        double extra = (distance - start) / (quality == 1 ? .55 : quality == 3 ? 1.8 : 1);
        return extra < 320 ? 1 : extra < 1200 ? 2 : 4;
    }
}
