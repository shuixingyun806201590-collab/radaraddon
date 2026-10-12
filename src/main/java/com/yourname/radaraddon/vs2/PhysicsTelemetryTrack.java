package com.yourname.radaraddon.vs2;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 单船遥测轨迹。必须独立顶层类，禁止 {@code PhysicsTelemetry$Track}。
 */
public final class PhysicsTelemetryTrack {
	long shipId;
	Vec3 lastPos;
	int stalledTicks;
	int movingGrace;
	boolean everMoved;
	boolean parked;
	double mass;
	double volume;
	double aabbMax;
	AABB aabb;
	Vec3 vel;
	String name;
	boolean nan;
	boolean closePair;
	long closePartnerId;
}
