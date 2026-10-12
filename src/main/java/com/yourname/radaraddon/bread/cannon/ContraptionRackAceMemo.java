package com.yourname.radaraddon.bread.cannon;

/**
 * 组装件挂架查找缓存。必须独立顶层类，禁止 {@code ContraptionRackAccess$Memo}。
 */
public record ContraptionRackAceMemo(int entityId, int dimHash, long tick) {
}
