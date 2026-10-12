package com.yourname.radaraddon.aps;

/** ECS 交战状态。必须独立顶层枚举，禁止 {@code ApsEngagementCoordinator$EngStatus}。 */
public enum ApsEngStatus {
	TRACK, ASSIGNED, LAUNCHED, KILL, LOST
}
