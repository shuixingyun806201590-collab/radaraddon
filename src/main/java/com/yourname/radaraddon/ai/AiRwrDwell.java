package com.yourname.radaraddon.ai;

import net.minecraft.world.phys.Vec3;

/** 每艘 AI 船自己的测向驻留。顶层类，tick 缓存不能拿内部类型。 */
public final class AiRwrDwell {
	int dfTicks;
	int dfNeed;
	long dfShip;
	int dfKind;
	boolean hasDesignate;
	Vec3 guess = Vec3.ZERO;
}
