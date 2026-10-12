package com.yourname.radaraddon.client.screen;

/**
 * 跟踪雷达中栏布局。必须独立顶层类，禁止 {@code TrackingRadarScreen$MidLayout}。
 */
public record TrackingRadarMidLayout(int wx, int wy, int ww, int bodyH, int opticH, int toiH) {
}
