package com.yourname.radaraddon.network;

/**
 * 反炮兵雷达炮位。必须独立顶层类，禁止 {@code CbrSyncPacket$Battery}。
 */
public record CbrSyncBattery(long shipId, float x, float y, float z, int rpm, int conf, int inflight) {
}
