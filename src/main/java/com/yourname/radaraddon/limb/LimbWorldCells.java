package com.yourname.radaraddon.limb;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;

/** LIMB-2: {@link LimbCells} read from the world in front of a limb base (server, assembly only). Top-level class. */
public final class LimbWorldCells implements LimbCells {
	private final ServerLevel level;
	private final BlockPos base;
	private final Direction facing;

	public LimbWorldCells(ServerLevel level, BlockPos base, Direction facing) {
		this.level = level;
		this.base = base;
		this.facing = facing;
	}

	@Override
	public int kind(int k, int a, int b) {
		return LimbAssembler.cell(level, LimbAssembler.at(base, facing, k, a, b), facing);
	}

	@Override
	public int[] hinge(int k, int a, int b) {
		BlockPos p = LimbAssembler.at(base, facing, k, a, b);
		return level.isLoaded(p) ? LimbHingeBlock.hingeOf(level.getBlockState(p)) : null;
	}
}
