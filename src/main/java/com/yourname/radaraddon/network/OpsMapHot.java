package com.yourname.radaraddon.network;

/**
 * 运维 GPS 热点。必须独立顶层类，禁止 {@code OpsMapSyncPacket$Hot}。
 */
public record OpsMapHot(int cx, int cz, int items, int living, int be, int score) {
}
