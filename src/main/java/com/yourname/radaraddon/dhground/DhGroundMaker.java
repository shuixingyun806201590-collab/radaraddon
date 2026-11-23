package com.yourname.radaraddon.dhground;

import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;

/**
 * PL-024 B: one world's rough ground, straight from its generator. A height is where the generator's bare ground (its
 * two-dimensional part: no caves, no jagged peaks) turns from solid to air, found by halving; a biome is the
 * generator's own answer for that place. No chunk is made, loaded or looked at, and nothing of the world is touched:
 * any thread may ask.
 * <p>
 * Halving finds the ground only where a column is solid below and air above. Where the bottom of the world is not
 * solid (the End: void between the islands, and air under every island) it would answer anything, the floor of the
 * world or some place in an island; so a column whose bottom is air has no ground ({@link DhGroundTile#NONE}), and
 * nothing is drawn for it.
 */
public final class DhGroundMaker {
	/** (neighbouring tiles are worked out close together in time: a hundred thousand heights, some megabytes, serve) */
	private static final int HEIGHTS_KEPT = 100_000;
	private final ChunkGenerator generator;
	private final RandomState random;
	private final DensityFunction density;
	private final Registry<Biome> biomes;
	private final int minY, maxY, sea;
	/** By place (the edge of a tile is the next tile's inside: a third of all heights are asked twice). */
	private final ConcurrentHashMap<Long, Short> heights = new ConcurrentHashMap<>();

	private DhGroundMaker(ServerLevel level, NoiseBasedChunkGenerator generator) {
		this.generator = generator;
		this.random = level.getChunkSource().randomState();
		this.density = random.router().initialDensityWithoutJaggedness();
		this.biomes = level.registryAccess().registryOrThrow(Registries.BIOME);
		this.minY = level.getMinBuildHeight();
		this.maxY = level.getMaxBuildHeight();
		this.sea = generator.getSeaLevel();
	}

	/** How far above the world's lowest y a column is looked at for being solid at the bottom. */
	private static final int BOTTOM = 8;

	/** Null for a world whose ground cannot be had this way: not made from noise, or with a roof (the first solid from the top is no ground there). */
	public static DhGroundMaker of(ServerLevel level) {
		if (level.dimensionType().hasCeiling()) return null;
		return level.getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator g ? new DhGroundMaker(level, g) : null;
	}

	public DhGroundTile make(int tx, int tz) {
		return make(DhGroundTile.LEGACY, tx, tz);
	}

	/** DH-B2-P2: a tile of any tier; the same work for each (8 x 8 cells, a row more about them), the cells wider. */
	public DhGroundTile make(int tier, int tx, int tz) {
		int n = DhGroundTile.N;
		short[] h = new short[DhGroundTile.LATTICE * DhGroundTile.LATTICE], b = new short[n * n];
		for (int i = -1; i <= n; i++) for (int j = -1; j <= n; j++) h[DhGroundTile.at(i, j)] = ground(DhGroundTile.middle(tier, tx, i), DhGroundTile.middle(tier, tz, j));
		for (int i = 0; i < n; i++) {
			for (int j = 0; j < n; j++) {
				if (h[DhGroundTile.at(i, j)] == DhGroundTile.NONE) {
					b[i * n + j] = -1;
					continue;
				}
				int top = Math.max(h[DhGroundTile.at(i, j)], sea);
				Holder<Biome> biome = generator.getBiomeSource().getNoiseBiome(DhGroundTile.middle(tier, tx, i) >> 2, top >> 2, DhGroundTile.middle(tier, tz, j) >> 2, random.sampler());
				b[i * n + j] = (short) biomes.getId(biome.value());
			}
		}
		return new DhGroundTile(tier, tx, tz, (short) sea, (short) minY, h, b);
	}

	private short ground(int x, int z) {
		long key = (long) x << 32 | (z & 0xFFFFFFFFL);
		Short was = heights.get(key);
		if (was != null) return was;
		int lo = minY, hi = maxY - 1;
		if (!(density.compute(new DensityFunction.SinglePointContext(x, minY + BOTTOM, z)) > 0)) lo = hi = DhGroundTile.NONE;
		while (hi - lo > 2) {
			int m = (lo + hi) >> 1;
			if (density.compute(new DensityFunction.SinglePointContext(x, m, z)) > 0) lo = m;
			else hi = m;
		}
		if (heights.size() > HEIGHTS_KEPT) heights.clear();
		heights.put(key, (short) lo);
		return (short) lo;
	}
}
