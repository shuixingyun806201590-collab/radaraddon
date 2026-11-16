package com.yourname.radaraddon.airc.game;

import com.yourname.radaraddon.world.LoadedBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * AIRC-3: how high the world's water stands about a ship: the highest water surface found in a few columns through the
 * ship's box (its middle and four points half way to its corners). The flooding takes that one height as the sea for the
 * whole ship. Only loaded blocks are read.
 */
public final class AircSea {
	private static final int REACH = 96;

	private AircSea() {
	}

	/** The world height of the water surface about the box, or NaN when none of the columns has water. */
	public static double surface(Level level, double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		double best = Double.NaN;
		for (int i = 0; i < 5; i++) {
			double fx = i == 0 ? 0.5 : (i & 1) == 0 ? 0.25 : 0.75, fz = i == 0 ? 0.5 : i < 3 ? 0.25 : 0.75;
			double h = column(level, at, (int) Math.floor(minX + (maxX - minX) * fx), (int) Math.floor(minZ + (maxZ - minZ) * fz), (int) Math.floor(minY) - 1, (int) Math.floor(maxY) + 1);
			if (!Double.isNaN(h) && !(h <= best)) best = h;
		}
		return best;
	}

	private static double column(Level level, BlockPos.MutableBlockPos at, int x, int z, int low, int high) {
		int y = Math.min(high, level.getMaxBuildHeight() - 1);
		low = Math.max(low, level.getMinBuildHeight());
		if (water(level, at.set(x, y, z))) {
			// under water at the box's top: up to the surface
			for (int k = 0; k < REACH && water(level, at.set(x, y + 1, z)); k++) y++;
		} else {
			for (int k = 0; k < REACH && y >= low && !water(level, at.set(x, y, z)); k++) y--;
			if (y < low || !water(level, at.set(x, y, z))) return Double.NaN;
		}
		BlockState s = LoadedBlocks.state(level, at.set(x, y, z));
		return s == null ? Double.NaN : y + s.getFluidState().getOwnHeight();
	}

	private static boolean water(Level level, BlockPos pos) {
		BlockState s = LoadedBlocks.state(level, pos);
		return s != null && s.getFluidState().is(FluidTags.WATER);
	}
}
