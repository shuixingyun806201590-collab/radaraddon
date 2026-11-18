package com.yourname.radaraddon.limb;

import net.minecraft.util.StringRepresentable;

/**
 * LIMB-3 R3h (user 11-18 「我要求改成130度 无非就是让玩家自己正放反放铰链」): which way a wide-angle joint
 * ({@link LimbWideJointBlock}) bends - {@code up}: 0..LimbKinematics#PITCH_WIDE (its tip rises, as built), {@code down}:
 * −PITCH_WIDE..0 (an arched leg's ankle). Block state {@code bend}. Top-level class.
 */
public enum LimbBend implements StringRepresentable {
	DOWN("down"), UP("up");

	private final String name;

	LimbBend(String name) {
		this.name = name;
	}

	@Override
	public String getSerializedName() {
		return name;
	}
}
