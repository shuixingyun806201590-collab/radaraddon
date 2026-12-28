package com.yourname.radaraddon.worldgen.continent;

import com.yourname.radaraddon.worldgen.zone.TerrainWorldScope;
import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
import it.unimi.dsi.fastutil.longs.Long2LongLinkedOpenHashMap;
import net.minecraft.core.HolderGetter;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

import java.util.Objects;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Detached native height samplers for the regional transition. Neither input graph contains the runtime overlay, so a
 * height request cannot recurse through the active generation NoiseChunk. Immutable heights are shared, while each
 * thread owns bounded native noise buffers. No server, level, actual chunk or live world RandomState is retained.
 */
public final class ContinentTransitionSampler {
	public static final int CACHE_CAPACITY = 2048;

	private final TerrainWorldSnapshot snapshot;
	private final ContinentOcean ocean;
	private final ContinentNativeColumns originalColumns;
	private final ContinentNativeColumns continentColumns;
	private final AtomicLong sampleMisses = new AtomicLong();
	// FINAL revisits the same column at every Y. Store both signed heights without
	// allocating boxed keys on hits, or pairs and linked-list nodes on eviction.
	private final Long2LongLinkedOpenHashMap cache = new Long2LongLinkedOpenHashMap(128);

	public ContinentTransitionSampler(NoiseGeneratorSettings original, NoiseGeneratorSettings continent,
			BiomeSource biomes, HolderGetter<NormalNoise.NoiseParameters> noises, long seed,
			TerrainWorldSnapshot snapshot) {
		this.snapshot = Objects.requireNonNull(snapshot, "terrain snapshot");
		Objects.requireNonNull(original, "original noise settings");
		Objects.requireNonNull(continent, "continent noise settings");
		Objects.requireNonNull(biomes, "biome source");
		Objects.requireNonNull(noises, "noise parameters");
		requireCurrent();
		if (snapshot.table() == null || snapshot.guide() == null)
			throw new IllegalArgumentException("Regional transition requires a completed continent snapshot");
		if (snapshot.guide().seed != seed)
			throw new IllegalArgumentException("Regional transition seed does not match its continent guide");
		ocean = snapshot.guide().version >= ContinentGuide.DEEP_OCEAN ? new ContinentOcean(snapshot) : null;
		LevelHeightAccessor originalHeight = LevelHeightAccessor.create(original.noiseSettings().minY(), original.noiseSettings().height());
		LevelHeightAccessor continentHeight = LevelHeightAccessor.create(continent.noiseSettings().minY(), continent.noiseSettings().height());
		try (TerrainWorldScope ignored = bind()) {
			originalColumns = new ContinentNativeColumns(original, RandomState.create(original, noises, seed), originalHeight);
			continentColumns = new ContinentNativeColumns(continent, RandomState.create(continent, noises, seed), continentHeight);
		}
		requireCurrent();
	}

	public TerrainWorldSnapshot snapshot() { return snapshot; }
	ContinentOcean ocean() { return ocean; }

	/** The immutable snapshot's distance field, never a newly started world's global table. */
	public double weightAt(int x, int z) {
		requireCurrent();
		return ContinentRegion.weight(snapshot.sea().distance(x, z));
	}

	/** Smooth target top-solid-block height. Callers use their exact original branches at the two band endpoints. */
	public double height(int x, int z) {
		double weight = weightAt(x, z);
		long heights = heights(x, z);
		int original = (int) (heights >> 32), continent = (int) heights;
		requireCurrent();
		return original + (continent - (double) original) * weight;
	}

	private long heights(int x, int z) {
		long key = ((long) x << 32) | (z & 0xffffffffL);
		long found;
		synchronized (cache) {
			found = cache.getAndMoveToLast(key);
			// Both heights may be zero, including for the special (0,0) key.
			if (found != 0L || cache.containsKey(key)) return found;
		}
		// Native sampling is deliberately outside the cache monitor: unrelated generation columns do not serialize.
		// Two concurrent misses may duplicate a pair, which is harmless and keeps the cache bound independent of jobs.
		long sampled;
		try (TerrainWorldScope ignored = bind()) {
			sampleMisses.incrementAndGet();
			sampled = ((long) originalColumns.top(x, z) << 32) | (continentColumns.top(x, z) & 0xffffffffL);
		}
		requireCurrent();
		synchronized (cache) {
			requireCurrent();
			found = cache.getAndMoveToLast(key);
			if (found == 0L && !cache.containsKey(key)) {
				if (cache.size() == CACHE_CAPACITY) cache.removeFirstLong();
				cache.put(key, sampled);
				found = sampled;
			}
		}
		requireCurrent();
		return found;
	}

	/** Diagnostic counters for bounded-cache verification; a miss means one pair of native column samples. */
	public long sampleMisses() { return sampleMisses.get(); }
	public int cacheSize() { synchronized (cache) { return cache.size(); } }
	public long nativeBufferBuilds() { return originalColumns.builds() + continentColumns.builds(); }
	/** Current thread only; each branch owns at most ContinentNativeColumns.BUFFER_CAPACITY buffers. */
	public int nativeBufferCount() { return originalColumns.bufferCount() + continentColumns.bufferCount(); }

	void requireCurrent() {
		if (!snapshot.isCurrent()) throw new CancellationException("Regional terrain snapshot is no longer current");
	}

	/** Reuse an enclosing worker's scope; standalone vanilla generation still binds the same immutable inputs. */
	TerrainWorldScope bind() {
		requireCurrent();
		return TerrainWorldSnapshot.bound() == snapshot ? null : TerrainWorldSnapshot.bind(snapshot);
	}
}
