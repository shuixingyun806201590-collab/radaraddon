package com.yourname.radaraddon.ai.ground.core;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.state.BlockState;

/** 地面 AI 核心的服务端 tick（GV-1）：顶层类单例，tick 路径不用 lambda。 */
public final class GroundCoreTicker implements BlockEntityTicker<GroundCoreBlockEntity> {
	public static final GroundCoreTicker INSTANCE = new GroundCoreTicker();

	private GroundCoreTicker() {
	}

	@Override
	public void tick(Level level, BlockPos pos, BlockState state, GroundCoreBlockEntity be) {
		be.serverTick();
	}
}
