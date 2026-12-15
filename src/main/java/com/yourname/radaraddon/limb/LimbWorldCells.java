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
		BlockPos p = LimbAssembler.at(base, facing, k, a, b);
        // CBC marks its tubes BLOCK. Only opt in during limb prism traversal,
        // never during glue expansion or general Create movement.
        if (level.isLoaded(p) && level.getBlockState(p).getBlock()
                instanceof com.yourname.radaraddon.cannon.lance.LanceModuleBlock) {
            return LimbChain.BLOCK;
        }
        return LimbAssembler.cell(level, p, facing);
	}

	@Override
	public int[] hinge(int k, int a, int b) {
		BlockPos p = LimbAssembler.at(base, facing, k, a, b);
		return level.isLoaded(p) ? LimbHingeBlock.hingeOf(level.getBlockState(p)) : null;
	}
}
