package com.yourname.radaraddon.firecontrol;

import net.minecraft.world.phys.Vec3;

/**
 * CBC 弹道解。必须独立顶层类，禁止 {@code FireControlSolver$Solution}。
 */
public record FireControlSolution(
		boolean ok,
		double pitchDeg,
		double yawDeg,
		double horizontalRange,
		double timeOfFlight,
		Vec3 aimPoint,
		Vec3 leadTarget,
		String failReason
) {
	public static FireControlSolution fail(String reason) {
		return new FireControlSolution(false, 0, 0, 0, 0, Vec3.ZERO, Vec3.ZERO, reason);
	}
}
