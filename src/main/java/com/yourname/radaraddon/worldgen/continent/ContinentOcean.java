package com.yourname.radaraddon.worldgen.continent;

import com.yourname.radaraddon.worldgen.continent.ContinentShaping.Bed;
import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.RandomState;

/** V9 only. Bound to the combined overworld router, never the private drainage graph or global world state. */
public final class ContinentOcean {
	private final TerrainWorldSnapshot snapshot;
	private final ThreadLocal<Columns> columns = ThreadLocal.withInitial(Columns::new);

	ContinentOcean(TerrainWorldSnapshot snapshot) { this.snapshot = snapshot; }

	static ContinentOcean from(RandomState state) {
		return state.router().finalDensity() instanceof ContinentRegionDensity r
				&& r.mode() == ContinentRegionDensity.Mode.FINAL ? r.sampler().ocean() : null;
	}

	// A worker revisits each XZ at every Y. Values retain neither the world nor the ThreadLocal.
	static final class Columns {
		private final long[] keys = new long[256];
		private final Bed[] beds = new Bed[256];
		Columns() { keys[0] = Long.MIN_VALUE; } // XZ=0 is a valid column

		Bed at(TerrainWorldSnapshot world, int x, int z) {
			int i = (x & 15) | ((z & 15) << 4);
			long key = ((long) x << 32) | (z & 0xffffffffL);
			if (keys[i] != key) {
				beds[i] = ContinentShaping.oceanBed(world.guide(), world.sea().distance(x, z), x, z);
				keys[i] = key;
			}
			return beds[i];
		}
	}

	Bed at(int x, int z) { return columns.get().at(snapshot, x, z); }

	void shape(double[] values, DensityFunction.ContextProvider provider) {
		Columns local = columns.get();
		for (int i = 0; i < values.length; i++) {
			DensityFunction.FunctionContext ctx = provider.forIndex(i);
			Bed bed = local.at(snapshot, ctx.blockX(), ctx.blockZ());
			if (bed != null) values[i] = bed.density(values[i], ctx.blockY());
		}
	}

	/** Vanilla can turn negative density into lava OR a pressure barrier. Override the open sea
	 * after density, before either decision. No picker changes in adjacent cave/shore columns. */
	public static Aquifer wrap(Aquifer vanilla, RandomState state, int x0, int z0, int span, int sea, BlockState water) {
		ContinentOcean ocean = from(state);
		if (ocean == null) return vanilla;
		Columns local = ocean.columns.get();
		Bed[] beds = null;
		for (int z = 0; z < span; z++) for (int x = 0; x < span; x++) {
			Bed bed = local.at(ocean.snapshot, x0 + x, z0 + z);
			if (bed == null || bed.high() >= sea) continue;
			if (beds == null) beds = new Bed[span * span];
			beds[z * span + x] = bed;
		}
		return beds == null ? vanilla : new SeaAquifer(vanilla, beds, x0, z0, span, sea, water);
	}

	private static final class SeaAquifer implements Aquifer {
		private final Aquifer vanilla;
		private final Bed[] beds;
		private final int x0, z0, span, sea;
		private final BlockState water;
		private boolean seaWater;

		SeaAquifer(Aquifer vanilla, Bed[] beds, int x0, int z0, int span, int sea, BlockState water) {
			this.vanilla = vanilla;
			this.beds = beds;
			this.x0 = x0;
			this.z0 = z0;
			this.span = span;
			this.sea = sea;
			this.water = water;
		}

		@Override public BlockState computeSubstance(DensityFunction.FunctionContext ctx, double density) {
			seaWater = false;
			if (density <= 0 && ctx.blockY() < sea) {
				int dx = ctx.blockX() - x0, dz = ctx.blockZ() - z0;
				if (dx >= 0 && dx < span && dz >= 0 && dz < span) {
					Bed bed = beds[dz * span + dx];
					if (bed != null && ctx.blockY() > bed.high()) {
						seaWater = true;
						return water;
					}
				}
			}
			return vanilla.computeSubstance(ctx, density);
		}

		@Override public boolean shouldScheduleFluidUpdate() {
			return !seaWater && vanilla.shouldScheduleFluidUpdate();
		}
	}
}
