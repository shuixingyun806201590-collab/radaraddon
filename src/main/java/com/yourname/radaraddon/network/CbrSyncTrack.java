package com.yourname.radaraddon.network;

/**
 * 反炮兵雷达航迹。必须独立顶层类，禁止 {@code CbrSyncPacket$Track}。
 */
public record CbrSyncTrack(int id, float x, float y, float z, float ox, float oy, float oz, long shipId) {
}
