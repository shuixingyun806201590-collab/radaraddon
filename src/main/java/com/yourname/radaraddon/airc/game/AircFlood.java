package com.yourname.radaraddon.airc.game;

import com.yourname.radaraddon.airc.AircPortal;
import com.yourname.radaraddon.airc.AircReach;
import com.yourname.radaraddon.airc.AircTopology;
import com.yourname.radaraddon.world.LoadedBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * AIRC-3: which pools of a ship the sea has a way into, by the first rule ({@link AircReach}). This side looks at the world:
 * for every opening to the outside, whether the world's water stands at its middle (or at its lowest corner: a tall opening
 * half under water) and how high. A reached pool is left to the world's own water; every other pool is dry.
 */
public final class AircFlood {
	private AircFlood() {
	}

	public static boolean[] reached(Level level, AircTopology t, double[] toWorld) {
		double[] top = new double[t.portals.length];
		double[] w = new double[3];
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		for (int i = 0; i < top.length; i++) {
			AircPortal p = t.portals[i];
			top[i] = Double.NaN;
			if (!p.exterior()) continue;
			double out = AircReach.outside(p);
			AircReach.point(t, p, (p.u0 + p.u1) * 0.5, (p.v0 + p.v1) * 0.5, out, toWorld, w);
			double h = waterTop(level, at, w[0], w[1], w[2]);
			if (Double.isNaN(h)) {
				AircReach.lowest(t, p, out, toWorld, w);
				h = waterTop(level, at, w[0], w[1], w[2]);
			}
			top[i] = h;
		}
		return AircReach.reached(t, toWorld, top);
	}

	/**
	 * How high the world's water stands over a point that is in water (the top of the highest water block of its column, up to
	 * 48 blocks above); NaN when the point is not in water or its chunk is not loaded.
	 */
	private static double waterTop(Level level, BlockPos.MutableBlockPos at, double x, double y, double z) {
		at.set((int) Math.floor(x), (int) Math.floor(y + 0.1), (int) Math.floor(z));
		BlockState s = LoadedBlocks.state(level, at);
		if (s == null || !s.getFluidState().is(FluidTags.WATER)) return Double.NaN;
		int top = at.getY();
		for (int k = 0; k < 48; k++) {
			at.setY(top + 1);
			BlockState above = LoadedBlocks.state(level, at);
			if (above == null || !above.getFluidState().is(FluidTags.WATER)) break;
			top++;
		}
		at.setY(top);
		BlockState highest = LoadedBlocks.state(level, at);
		return top + (highest == null ? 1f : highest.getFluidState().getOwnHeight());
	}
}
