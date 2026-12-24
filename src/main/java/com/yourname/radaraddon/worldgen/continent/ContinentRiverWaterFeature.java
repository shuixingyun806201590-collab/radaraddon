package com.yourname.radaraddon.worldgen.continent;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraft.world.level.material.Fluids;
import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;

/**
 * TERR-2 (card 3.3) {@code radaraddon:continent_river_water}, in the {@code fluid_springs} step of every overworld biome (Forge
 * biome modifier of the pack): in the river channels of this chunk, water sources from the bed up to the reach's water level.
 * Only writes inside its own chunk (C2ME-safe); neighbours are only read. A source next to air (a step down to a lower reach, a
 * neighbour chunk not filled yet) gets a fluid tick, so the steps become falls. The grass the surface rule left on the bed turns
 * to gravel. Outside the guide (no pack, no zone, no river near) it does nothing.
 */
public final class ContinentRiverWaterFeature extends Feature<NoneFeatureConfiguration> {
	public ContinentRiverWaterFeature() {
		super(NoneFeatureConfiguration.CODEC);
	}

	@Override
	public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
		WorldGenLevel level = ctx.level();
		// review must-do 3: the biome modifier adds this to overworld biomes; another dimension using them gets nothing
		if (level.getLevel().dimension() != net.minecraft.world.level.Level.OVERWORLD) return false;
		TerrainWorldSnapshot snapshot = TerrainWorldSnapshot.capture(level.getLevel().getServer(), level.getSeed());
		if (snapshot == null || snapshot.table() == null) return false;
		ContinentGuide g = snapshot.guide();
		if (g == null) return false;
		// v3 water is already present at CARVERS, before structures/trees inspect their ground. A late feature would
		// conceal a missed early hook and could drown a structure instead of rejecting its site.
		// V3 reuses this registered biome step for bank, shallow-water and rural scenery in unfinished chunks.
		if (g.version >= 3) {
			boolean scenery = ContinentScenery.place(level, ctx.origin(), snapshot);
			boolean slopes = g.version >= ContinentGuide.TERRACES && TerraceSurface.place(level, ctx.origin(), snapshot);
			return scenery || slopes;
		}
		if (!g.hasRivers()) return false;
		int cx = ctx.origin().getX() & ~15, cz = ctx.origin().getZ() & ~15;
		if (!g.nearRiver(cx, cz) && !g.nearRiver(cx + 15, cz) && !g.nearRiver(cx, cz + 15) && !g.nearRiver(cx + 15, cz + 15)) return false;
		double[] r = new double[3];
		BlockState water = Blocks.WATER.defaultBlockState();
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(), q = new BlockPos.MutableBlockPos();
		boolean any = false;
		for (int dx = 0; dx < 16; dx++)
			for (int dz = 0; dz < 16; dz++) {
				int x = cx + dx, z = cz + dz;
				if (snapshot.table().distance(x, z) > ContinentRegion.INNER) continue;
				if (!g.river(x, z, r) || r[0] >= r[1] / 2) continue;
				int wl = (int) Math.floor(Math.max(63, r[2]));
				int bed = (int) ContinentShaping.bedY(wl, r[1]);
				p.set(x, bed, z);
				if (level.getBlockState(p).is(Blocks.GRASS_BLOCK)) level.setBlock(p, Blocks.GRAVEL.defaultBlockState(), 2);
				for (int y = bed + 1; y <= wl; y++) {
					p.set(x, y, z);
					if (!level.getBlockState(p).isAir()) continue;
					level.setBlock(p, water, 2);
					any = true;
					boolean open = false;
					for (Direction d : Direction.Plane.HORIZONTAL) {
						q.setWithOffset(p, d);
						if (level.getBlockState(q).isAir()) { open = true; break; }
					}
					if (!open) { q.setWithOffset(p, Direction.DOWN); open = level.getBlockState(q).isAir(); }
					if (open) level.scheduleTick(p.immutable(), Fluids.WATER, 0);
				}
			}
		return any;
	}
}

