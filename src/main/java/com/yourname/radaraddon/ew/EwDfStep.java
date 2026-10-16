package com.yourname.radaraddon.ew;

import net.minecraft.world.phys.Vec3;

/** 测向驻留走一步的结果。顶层 record，吊舱 tick 不持有内部类型。 */
public record EwDfStep(
		int dfTicks,
		int dfNeed,
		long dfShip,
		int dfKind,
		Vec3 guess,
		boolean locked,
		long emitterShipId) {
}
