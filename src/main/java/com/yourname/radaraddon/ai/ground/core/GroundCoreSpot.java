package com.yourname.radaraddon.ai.ground.core;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/** 一个已加载的地面 AI 核心：维度、船坞坐标。顶层数据类。 */
final class GroundCoreSpot {
	final Level level;
	final BlockPos pos;

	GroundCoreSpot(Level level, BlockPos pos) {
		this.level = level;
		this.pos = pos;
	}
}
