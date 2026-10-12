package com.yourname.radaraddon.network;

import java.util.UUID;

/**
 * GPS 世界图本舰弹药点。必须独立顶层类，禁止 {@code WorldMapSaPacket$Mun}。
 */
public record WorldMapSaMun(UUID id, float x, float y, float z, float vx, float vz, byte type) {
}
