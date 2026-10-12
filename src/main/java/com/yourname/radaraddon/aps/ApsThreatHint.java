package com.yourname.radaraddon.aps;

import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/** ECS 威胁提示。必须独立顶层类，禁止 {@code ApsEngagementCoordinator$ThreatHint}。 */
public record ApsThreatHint(UUID threatId, double distance, double ttiSec, boolean closing, Vec3 pos,
		boolean inboundToSelf, double closingSpeed, double cpaM) {
	public ApsThreatHint(UUID threatId, double distance, double ttiSec, boolean closing, Vec3 pos) {
		this(threatId, distance, ttiSec, closing, pos, false, 0, 999);
	}
}
