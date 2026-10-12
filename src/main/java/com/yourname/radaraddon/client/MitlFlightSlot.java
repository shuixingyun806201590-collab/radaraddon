package com.yourname.radaraddon.client;

import java.util.UUID;

/**
 * 人在回路：一枚已出膛、尚未爆炸的可控弹药。
 * 顶层类，禁止做成 EventBus / Screen 内部类。
 */
public final class MitlFlightSlot {
    public int entityId;
    public UUID uuid;
    public String label;
    public long bornMs;

    public MitlFlightSlot(int entityId, UUID uuid, String label, long bornMs) {
        this.entityId = entityId;
        this.uuid = uuid;
        this.label = (label == null || label.isEmpty()) ? "MSL" : label;
        this.bornMs = bornMs;
    }
}
