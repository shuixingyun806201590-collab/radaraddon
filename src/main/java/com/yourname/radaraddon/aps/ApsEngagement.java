package com.yourname.radaraddon.aps;

import java.util.UUID;

/**
 * ECS 交战记录。必须独立顶层类，禁止 {@code ApsEngagementCoordinator$Engagement}。
 * {@code statusAtMs} 是本状态写入的时间：失联保留期从这里算，不从发射时间算。
 */
public record ApsEngagement(UUID threatId, ApsEngStatus status, int interceptorId, long launchedAtMs, long statusAtMs) {
    public ApsEngagement(UUID threatId, ApsEngStatus status, int interceptorId, long launchedAtMs) {
        this(threatId, status, interceptorId, launchedAtMs, launchedAtMs);
    }

    public ApsEngagement withStatus(ApsEngStatus next, long nowMs) {
        return new ApsEngagement(threatId, next, interceptorId, launchedAtMs, nowMs);
    }
}
