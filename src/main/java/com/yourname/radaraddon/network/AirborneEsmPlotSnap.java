package com.yourname.radaraddon.network;

/**
 * 机载 ESM 辐射源点。必须独立顶层类，禁止 {@code AirborneEsmPlotPacket$Plot}。
 */
public record AirborneEsmPlotSnap(double x, double y, double z, float radius, byte kind, long shipId) {
}
