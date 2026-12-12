package com.yourname.radaraddon.worldgen.continent;

import com.yourname.radaraddon.worldgen.zone.ZoneDistanceTable;
import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/**
 * TERR-2 (card 3.3) {@code radaraddon:continent_fill_gaps}, in the {@code raw_generation} step of every overworld biome: on the
 * zone's land columns of this chunk, air gaps of at most {@link GapFill#MAX_GAP} blocks whose top lies within {@link GapFill#DEPTH} blocks under
 * the surface are filled with the block under the gap (card 2: the thin rock sheets left where caves graze the surface). Open
 * river channels have no rock over them and are untouched. Only writes inside its own chunk.
 */
public final class ContinentFillGapsFeature extends Feature<NoneFeatureConfiguration> {
	
	public ContinentFillGapsFeature() {
		super(NoneFeatureConfiguration.CODEC);
	}

	@Override
	public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
		WorldGenLevel level = ctx.level();
		// review must-do 3: the biome modifier adds this to overworld biomes; another dimension using them gets nothing
		if (level.getLevel().dimension() != net.minecraft.world.level.Level.OVERWORLD) return false;
		TerrainWorldSnapshot snapshot = TerrainWorldSnapshot.capture(level.getLevel().getServer(), level.getSeed());
		if (snapshot == null || snapshot.guide() == null || snapshot.table() == null) return false;
		// v3 closes the terrain density and carvers before decorations. Never repair it from a feature-time heightmap.
		if (snapshot.guide().version >= 3) return false;
		ZoneDistanceTable t = snapshot.table();
		int cx = ctx.origin().getX() & ~15, cz = ctx.origin().getZ() & ~15;
		if (t.distance(cx + 8, cz + 8) > 16) return false;        // the whole chunk is outside the zone
		int minY = level.getMinBuildHeight();
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		boolean any = false;
		for (int dx = 0; dx < 16; dx++)
			for (int dz = 0; dz < 16; dz++) {
				int x = cx + dx, z = cz + dz;
				if (t.distance(x, z) >= 0) continue;
				int top = naturalTop(level, x, z, minY);
				if (top < 63) continue;                               // not land
				p.set(x, top, z);
				if (!level.getFluidState(p).isEmpty()) continue;
				final int fx = x, fz = z;
				any |= GapFill.fillColumn(new GapFill.Column() {
					public boolean air(int y) { return level.getBlockState(p.set(fx, y, fz)).isAir(); }
					public boolean fillable(int y) { return ContinentNaturalSurface.ground(level.getBlockState(p.set(fx, y, fz))); }
					public void copy(int from, int y) { BlockState s = level.getBlockState(p.set(fx, from, fz)); level.setBlock(p.set(fx, y, fz), s, 2); }
					public int neighbourMinTop() {
						int a = naturalTop(level, fx + 1, fz, minY), b = naturalTop(level, fx - 1, fz, minY);
						int c = naturalTop(level, fx, fz + 1, minY), d = naturalTop(level, fx, fz - 1, minY);
						// Unknown/fluid/structure neighbours cannot authorize removing a cap or raising this column.
						if (a == ContinentNaturalSurface.NO_GROUND || b == ContinentNaturalSurface.NO_GROUND
								|| c == ContinentNaturalSurface.NO_GROUND || d == ContinentNaturalSurface.NO_GROUND) return top;
						return Math.min(Math.min(a, b), Math.min(c, d));
					}
					public void clear(int y) { level.setBlock(p.set(fx, y, fz), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2); }
				}, top, minY);
			}
		return any;
	}

	private static int naturalTop(WorldGenLevel level, int x, int z, int minY) {
		return ContinentNaturalSurface.top(level, x, z,
				Math.min(level.getMaxBuildHeight() - 1, level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x, z) - 1), minY);
	}
}

