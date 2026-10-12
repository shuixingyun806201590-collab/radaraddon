package com.yourname.radaraddon.aps;

import java.util.UUID;

/** ECS 交战记录。必须独立顶层类，禁止 {@code ApsEngagementCoordinator$Engagement}。 */
public record ApsEngagement(UUID threatId, ApsEngStatus status, int interceptorId, long launchedAtMs) {
}
