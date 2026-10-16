package com.yourname.radaraddon.network;

/**
 * 传感器 C2S 距离门：两个位置都必须由 {@link NetworkGuards#allowSensorC2S} 判过。
 * 本类不算直线距离（船坞坐标约 2.8e7，直线距离会把船上合法操作判成超距）。
 */
public final class SensorC2SGate {

    private SensorC2SGate() {}

    public static boolean allow(boolean nearSource, boolean nearResolved) {
        return nearSource && nearResolved;
    }
}
