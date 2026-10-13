package com.yourname.radaraddon.guidance;

/**
 * 空空/地空过靶后的再拦截。后向角还在视场内就继续；
 * 超出后只有转弯半径明显小于当前距离才允许拉回来，不是一过 90° 就报废。
 */
public final class AamRecover {

    private AamRecover() {}

    public static boolean allow(double losRad, double overshootRad, double speedBpt, double latAccel, double dist) {
        if (!Double.isFinite(losRad) || losRad < 0.0) return false;
        if (losRad <= overshootRad) return true;
        double vBps = Math.max(0.0, speedBpt) * 20.0;
        double radius = latAccel > 1.0 ? (vBps * vBps) / latAccel : 1.0e9;
        return dist > 1.0 && radius < dist * 0.55 && speedBpt > 0.8;
    }
}
