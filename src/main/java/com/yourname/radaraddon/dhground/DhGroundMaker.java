package com.yourname.radaraddon.dhground;

import java.util.concurrent.ConcurrentHashMap;
import com.yourname.radaraddon.worldgen.continent.WonderMesh;
import com.yourname.radaraddon.worldgen.continent.CoastArchetype;
import com.yourname.radaraddon.worldgen.continent.TrunkSegment;
import com.yourname.radaraddon.worldgen.continent.TrunkSurface;
import com.yourname.radaraddon.worldgen.continent.WildlandField;
import com.yourname.radaraddon.worldgen.zone.TerrainWorldSnapshot;
import com.yourname.radaraddon.worldgen.zone.TerrainWorldScope;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.EmptyBlockGetter;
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
	private final DensityFunction density, plain;
	/** meshFinalDensity: the generator's final density, as is and with the column cache (null when off). */
	private final DensityFunction finalPlain, finalCached;
	/** The climate sampler for biome asks, its six functions sharing one column cache (Fable 11-24; DhGroundColumnCache.wrapShared). */
	private final net.minecraft.world.level.biome.Climate.Sampler climate;
	/** Fable 11-23: the column cache proven the same, column by column, while DhGroundConfig.verifyColumnCache is on (/radar_dhground). */
	public static final java.util.concurrent.atomic.AtomicLong COLUMNS_CHECKED = new java.util.concurrent.atomic.AtomicLong(), COLUMNS_DIFFERENT = new java.util.concurrent.atomic.AtomicLong(),
		TILES_CHECKED = new java.util.concurrent.atomic.AtomicLong(), TILES_DIFFERENT = new java.util.concurrent.atomic.AtomicLong();
	private static final ThreadLocal<boolean[]> TILE_DIFFERS = ThreadLocal.withInitial(() -> new boolean[1]);
	private final Registry<Biome> biomes;
	private final int minY, maxY, sea;
	private final TerrainWorldSnapshot terrain;
	private final DhGroundContinent continent;
	/** By place (the edge of a tile is the next tile's inside: a third of all heights are asked twice). */
	private final ConcurrentHashMap<Long, Short> heights = new ConcurrentHashMap<>();

	/** How heights are had: the rough guess alone; the final density near the sea only (meshFinalDensityCoast); the final density everywhere (meshFinalDensity). */
	public static final int HEIGHTS_ROUGH = 0, HEIGHTS_COAST = 1, HEIGHTS_FINAL = 2;
	/** FM2-2 bench: the generator's own base column (NoiseBasedChunkGenerator.getBaseHeight, OCEAN_FLOOR_WG: vanilla's interpolation and aquifers), not in the config yet. */
	public static final int HEIGHTS_BASE = 3;
	/** For HEIGHTS_BASE: the level (the generator's height accessor). */
	private final ServerLevel level;
	private final net.minecraft.world.level.LevelHeightAccessor heightAccessor;
	/** Blocks under and over the sea within which (by the rough guess) HEIGHTS_COAST asks the final density. */
	public static final int COAST_BELOW = 24, COAST_ABOVE = 24;
	private final int coastBelow, coastAbove;
	private final int heightsBy;

	/** The configured way (DhGroundConfig). */
	public static int heightsConfigured() {
		return DhGroundConfig.meshFinalDensity() ? HEIGHTS_FINAL : DhGroundConfig.meshFinalDensityCoast() ? HEIGHTS_COAST : HEIGHTS_ROUGH;
	}

	private DhGroundMaker(ServerLevel level, NoiseBasedChunkGenerator generator) {
		this(level, generator, heightsConfigured());
	}

	private DhGroundMaker(ServerLevel level, NoiseBasedChunkGenerator generator, int heightsBy) {
		this(level, generator, heightsBy, CACHE_BITS, COAST_BELOW, COAST_ABOVE);
	}

	private DhGroundMaker(ServerLevel level, NoiseBasedChunkGenerator generator, int heightsBy, int cacheBits, int coastBelow, int coastAbove) {
		this(level, generator, level.getChunkSource().randomState(), level.registryAccess().registryOrThrow(Registries.BIOME), level,
				level.dimension().equals(net.minecraft.world.level.Level.OVERWORLD), TerrainWorldSnapshot.capture(level.getServer(), level.getSeed()),
				heightsBy, cacheBits, coastBelow, coastAbove);
	}

	/** Existing offline generator benches can use the identical production sampler without constructing a game server. */
	DhGroundMaker(NoiseBasedChunkGenerator generator, RandomState random, Registry<Biome> biomes,
			net.minecraft.world.level.LevelHeightAccessor height, boolean overworld, TerrainWorldSnapshot terrain, int heightsBy) {
		this(null, generator, random, biomes, height, overworld, terrain, heightsBy, CACHE_BITS, COAST_BELOW, COAST_ABOVE);
	}

	private DhGroundMaker(ServerLevel level, NoiseBasedChunkGenerator generator, RandomState random, Registry<Biome> biomes,
			net.minecraft.world.level.LevelHeightAccessor height, boolean overworld, TerrainWorldSnapshot terrain,
			int heightsBy, int cacheBits, int coastBelow, int coastAbove) {
		this.terrain = java.util.Objects.requireNonNull(terrain, "terrain inputs not ready");
		try (TerrainWorldScope scope = TerrainWorldSnapshot.bind(terrain)) {
		this.heightsBy = heightsBy;
		this.level = level;
		this.heightAccessor = height;
		this.coastBelow = coastBelow;
		this.coastAbove = coastAbove;
		this.cacheBits = cacheBits;
		this.biomeCache = new java.util.concurrent.atomic.AtomicLongArray(1 << cacheBits);
		this.generator = generator;
		this.random = random;
		this.continent = new DhGroundContinent(terrain, overworld, random.router().finalDensity());
		// (its two-dimensional parts once a column, not once a height: DhGroundColumnCache; the same values)
		// (a copy of the router's function for this class's own asking only: the router, the random state and chunk making
		// are not touched)
		// (11-24 height profile, bench: the ground 4-6 blocks under the generator's own (13 on a coarser tier's points), the
		// shore's snow under the sea: initialDensityWithoutJaggedness is vanilla's rough first guess. finalDensity (the real
		// one, slower) where meshFinalDensity is on)
		this.plain = random.router().initialDensityWithoutJaggedness();
		this.density = DhGroundColumnCache.wrap(plain, height.getMinBuildHeight(), height.getMaxBuildHeight());
		// (Fable 11-24: the final density has caves and aquifers, not one way along y: never halved; looked down from over the
		// rough guess, see ground)
		this.finalPlain = heightsBy == HEIGHTS_COAST || heightsBy == HEIGHTS_FINAL || continent.active() ? continent.surfaceDensity() : null;
		this.finalCached = finalPlain == null ? null : DhGroundColumnCache.wrap(finalPlain, height.getMinBuildHeight(), height.getMaxBuildHeight());
		this.biomes = biomes;
		net.minecraft.world.level.biome.Climate.Sampler s = random.sampler();
		DensityFunction[] c = DhGroundColumnCache.wrapShared(new DensityFunction[] {s.temperature(), s.humidity(), s.continentalness(), s.erosion(), s.depth(), s.weirdness()}, height.getMinBuildHeight(), height.getMaxBuildHeight());
		this.climate = DhGroundConfig.meshSharedClimate() ? new net.minecraft.world.level.biome.Climate.Sampler(c[0], c[1], c[2], c[3], c[4], c[5], s.spawnTarget()) : s;
		this.minY = height.getMinBuildHeight();
		this.maxY = height.getMaxBuildHeight();
		this.sea = generator.getSeaLevel();
		}
	}

	/** An old world's task is allowed to finish computing, but may not publish or populate another world's cache. */
	public boolean current() { return terrain.isCurrent(); }
	public boolean current(ServerLevel other) { return level == other && current(); }
	public long terrainFingerprint() throws java.io.IOException { return continent.fingerprint(); }
	private void checkCurrent() {
		if (!current()) throw new java.util.concurrent.CancellationException("far terrain world changed");
	}

	/**
	 * Fable 11-24 (33 ms of CPU a tile against 17 earlier): each stage's CPU time over all tiles made with colours (ns):
	 * heights, kinds (from the heights), biomes, snow and rock, the rest (codes, palette, tile).
	 */
	public static final java.util.concurrent.atomic.AtomicLong[] STAGE = {new java.util.concurrent.atomic.AtomicLong(), new java.util.concurrent.atomic.AtomicLong(), new java.util.concurrent.atomic.AtomicLong(), new java.util.concurrent.atomic.AtomicLong(), new java.util.concurrent.atomic.AtomicLong()};
	public static final java.util.concurrent.atomic.AtomicLong STAGED = new java.util.concurrent.atomic.AtomicLong();
	public static final String[] STAGES = {"heights", "kinds", "biomes", "snow", "rest"};
	/** Biome asks of the generator (each quart once a tile): at samples, at samples' quarters (the coarse tiers' majority). */
	public static final java.util.concurrent.atomic.AtomicLong ASKS = new java.util.concurrent.atomic.AtomicLong(), SUB_ASKS = new java.util.concurrent.atomic.AtomicLong();
	private static final java.lang.management.ThreadMXBean CPU = java.lang.management.ManagementFactory.getThreadMXBean();

	private static long cpu() {
		return CPU.isCurrentThreadCpuTimeSupported() ? CPU.getCurrentThreadCpuTime() : System.nanoTime();
	}

	/** How far above the world's lowest y a column is looked at for being solid at the bottom. */
	private static final int BOTTOM = 8;

	/** Null for a world whose ground cannot be had this way: not made from noise, or with a roof (the first solid from the top is no ground there). */
	public static DhGroundMaker of(ServerLevel level) {
		if (level.dimensionType().hasCeiling() || TerrainWorldSnapshot.capture(level.getServer(), level.getSeed()) == null) return null;
		return level.getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator g ? new DhGroundMaker(level, g) : null;
	}

	/** The same with the heights had a given way (HEIGHTS_*; the bench compares them). */
	public static DhGroundMaker of(ServerLevel level, int heightsBy) {
		if (level.dimensionType().hasCeiling() || TerrainWorldSnapshot.capture(level.getServer(), level.getSeed()) == null) return null;
		return level.getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator g ? new DhGroundMaker(level, g, heightsBy) : null;
	}

	/** The bench: heights had a given way, a biome cache of 2^cacheBits, the coast band from `below` under the sea to `above` over it. */
	static DhGroundMaker of(ServerLevel level, int heightsBy, int cacheBits, int below, int above) {
		if (TerrainWorldSnapshot.capture(level.getServer(), level.getSeed()) == null) return null;
		return level.getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator g ? new DhGroundMaker(level, g, heightsBy, cacheBits, below, above) : null;
	}

	/**
	 * The column's height by the way set: the rough guess; the final density everywhere; or (HEIGHTS_COAST) the final density
	 * where the rough guess is from `below` under the sea to `above` over it, the rough guess elsewhere. (Bench 11-24: a probe
	 * of the sea's level alone, the rest left rough, drew more shore land as sea, 11% against 5: the mesh draws between
	 * samples, a shallow floor left rough pulls the shore out; and cost as much, the first density asked in a column being
	 * the dear one.)
	 */
	private int finer(DensityFunction fine, int x, int z, int guess, WonderMesh.Column relief) {
		if (fine == null || guess == DhGroundTile.NONE) return guess;
		if (heightsBy == HEIGHTS_FINAL || continent.refine(x, z) || heightsBy == HEIGHTS_COAST && guess >= sea - coastBelow && guess <= sea + coastAbove) return scan(fine, x, z, guess, relief);
		return guess;
	}

	public DhGroundTile make(int tx, int tz) {
		return make(DhGroundTile.LEGACY, tx, tz);
	}

	/** DH-B2-P2: a tile of any tier; the same work for each (8 x 8 cells, a row more about them), the cells wider. */
	public DhGroundTile make(int tier, int tx, int tz) {
		return make(tier, tx, tz, true);
	}

	/** `colours`: with colour codes (FAR-MESH; about twice the rest's work: a biome for each of 32 x 32 samples). */
	public DhGroundTile make(int tier, int tx, int tz, boolean colours) {
		checkCurrent();
		try (TerrainWorldScope scope = TerrainWorldSnapshot.bind(terrain)) {
		TILE_DIFFERS.get()[0] = false;
		DhGroundTile made = makeTile(tier, tx, tz, colours);
		if (DhGroundConfig.verifyColumnCache()) {
			TILES_CHECKED.incrementAndGet();
			if (TILE_DIFFERS.get()[0]) TILES_DIFFERENT.incrementAndGet();
		}
		checkCurrent();
		return made;
		}
	}

	private DhGroundTile makeTile(int tier, int tx, int tz, boolean colours) {
		int n = DhGroundTile.N;
		WonderMesh mesh = continent.wonders(tier, tx, tz);
		short[] h = new short[DhGroundTile.LATTICE * DhGroundTile.LATTICE], b = new short[n * n];
		long c0 = cpu();
		for (int i = -1; i <= n; i++) for (int j = -1; j <= n; j++) h[DhGroundTile.at(i, j)] = ground(DhGroundTile.middle(tier, tx, i), DhGroundTile.middle(tier, tz, j), mesh);
		for (int i = 0; i < n; i++) {
			for (int j = 0; j < n; j++) {
				if (h[DhGroundTile.at(i, j)] == DhGroundTile.NONE) {
					b[i * n + j] = -1;
					continue;
				}
				// (with colour codes, the cell's biome is its middle colour sample's, asked there anyway)
				if (colours) continue;
				int top = Math.max(h[DhGroundTile.at(i, j)], sea);
				Holder<Biome> biome = generator.getBiomeSource().getNoiseBiome(DhGroundTile.middle(tier, tx, i) >> 2, top >> 2, DhGroundTile.middle(tier, tz, j) >> 2, random.sampler());
				b[i * n + j] = (short) biomes.getId(biome.value());
			}
		}
		DhGroundTile plain = new DhGroundTile(tier, tx, tz, (short) sea, (short) minY, h, b);
		if (!colours) return plain;
		// (11-25, corner sampling: the mesh's vertices are the cells' corners, sampled there, not the four cells' mean; the boxes'
		// tiles have none: they draw cells)
		short[] corners = new short[DhGroundTile.CORNERS * DhGroundTile.CORNERS];
		int size = DhGroundTile.size(tier), cell = DhGroundTile.cell(tier);
		for (int i = -1; i <= n + 1; i++) for (int j = -1; j <= n + 1; j++) corners[(i + 1) * DhGroundTile.CORNERS + j + 1] = ground(tx * size + i * cell, tz * size + j * cell, mesh);
		plain = plain.withCorners(corners);
		// (FM2-1b adaptive cells, card §3h: tier 0, while the server is not too busy (DhGroundServer.adaptiveLevel); the split
		// decided and the samples taken by the same column heights as the corners, so a cell is split the same in every tile)
		DhGroundFine fine = tier == 0 && DhGroundConfig.meshAdaptive() && DhGroundServer.adaptiveLevel() >= 2 ? DhGroundFine.make((x, z) -> ground(x, z, mesh), plain, ADAPTIVE_EDGE_OFF, true, true, splits) : null;
		if (splits.size() > SPLITS_KEPT) splits.clear();
		if (continent.v9() && DhGroundConfig.meshAdaptive()) {
			fine = DhGroundEnvelope.refine(plain, fine, continent, mesh);
		}
		if (fine != null) {
			ADAPTIVE_TILES.incrementAndGet();
			ADAPTIVE_CELLS.addAndGet(fine.splitCells());
			plain = plain.withFine(fine);
		}
		plain = continent.water(plain, mesh);
		STAGE[0].addAndGet(cpu() - c0);
		STAGED.incrementAndGet();
		if (continent.v9() && mesh == null) {
			WonderMesh candidate = continent.wonders();
			int x = tx*size, z = tz*size;
			if (candidate != null && candidate.intersects(x-450,z-450,x+size+450,z+size+450))
				return colours(plain, candidate);
		}
		return colours(plain, mesh);
	}

	/**
	 * FAR-MESH: the tile's colour codes ({@link DhGroundColours}): what is there from its heights, the biome by the generator at
	 * each sample ({@link DhGroundColours#biomes}).
	 */
	private DhGroundTile colours(DhGroundTile t, WonderMesh mesh) {
		int side = DhGroundColours.SIDE, cell = t.cell();
		long c0 = cpu();
		int[] kinds = DhGroundColours.kinds(t);
		long c1 = cpu();
		STAGE[1].addAndGet(c1 - c0);
		byte[] codes = new byte[2 * side * side];
		short[] palette = new short[DhGroundColours.PALETTE];
		int used = 0;
		// (Fable 11-23: adaptive, not coarser: a biome every second sample, and every sample only where those differ; and once
		// a quart, four blocks, as the generator has them, for the finest tier where two samples share one)
		java.util.HashMap<Long, Integer> quarts = new java.util.HashMap<>();
		double x0 = (double) t.tx * t.size(), z0 = (double) t.tz * t.size(), step = (double) cell / DhGroundColours.SUB;
		DhGroundColours.BiomeAt at = (si, sj) -> biomeAt(t, quarts, x0 + (si + 0.5) * step, z0 + (sj + 0.5) * step, (si + 0.5) / DhGroundColours.SUB, (sj + 0.5) / DhGroundColours.SUB, ASKS);
		// (PL-025 §8 ⑦: where biomes meet, a sample the most of its quarters; Fable 11-24, stage timing: biomes 39 of 41 ms a tile:
		// from tier 3 up only (a sample 16 blocks and more: the fragments seen from high up), not tier 2)
		DhGroundColours.SubBiomeAt sub = t.tier < 3 ? null : (si, sj, k) -> {
			double fx = si + 0.25 + 0.5 * (k & 1), fz = sj + 0.25 + 0.5 * (k >> 1);
			return biomeAt(t, quarts, x0 + fx * step, z0 + fz * step, fx / DhGroundColours.SUB, fz / DhGroundColours.SUB, SUB_ASKS);
		};
		// (every fourth sample first: Fable 11-24, a coarser edge, kept as a comparison only: meshBiomeLattice4, off)
		DhGroundColours.BiomeAt lerp = DhGroundConfig.meshClimateLerp() ? lerpAsk(t, x0, z0, step) : null;
		if (lerp != null) at = lerp;
		// (Fable 11-24, a: the coarse tiers' majority from the 3 x 3 samples about, no quarters asked; tier 2 up as ⑦ had it)
		int[] ids = DhGroundConfig.meshBiomeLattice4() ? DhGroundColours.biomes(at, sub, kinds) : t.tier >= 2 ? DhGroundColours.biomesMajority(at) : DhGroundColours.biomes(at);
		long c2 = cpu();
		STAGE[2].addAndGet(c2 - c1);
		// (Fable 11-24: per biome once a tile: its tags, and from what height it can snow (vanilla: base temperature falling 0.05
		// a 40 blocks over 80, snow under 0.15); coldEnoughToSnow asked only within 24 blocks of that line, else the line decides)
		java.util.HashMap<Integer, Object[]> per = new java.util.HashMap<>();
		// (snow where vanilla would snow: the sample's biome cold enough at its ground's height (it cools with height: a snow line
		// on temperate mountains, none on warm ones however high); user / Fable 11-24: no fixed height over the sea. Truth check
		// 11-24 (frozen peaks, groves: snowed steep slopes drawn as stone, bare stone drawn as snow): where it snows, stone only
		// past a slope of 2 (63 degrees), between 1 and 2 still snow; on mountain slopes / peaks about 15% bare rock in patches,
		// by the world's place (the same at every tier); warm ground keeps stone past 1)
		BlockPos.MutableBlockPos at2 = new BlockPos.MutableBlockPos();
		double half = 0.5 / DhGroundColours.SUB;
		for (int si = 0; si < side; si++) for (int sj = 0; sj < side; sj++) {
			int k = si * side + sj;
			if (kinds[k] != DhGroundColours.GROUND && kinds[k] != DhGroundColours.STONE && kinds[k] != DhGroundColours.SAND) continue;
			Object[] pb = per.computeIfAbsent(ids[k], id -> {
				Biome bb = biomes.byId(id);
				Holder<Biome> hh = biomes.getHolder(id).orElse(null);
				if (bb == null) return new Object[] {null};
				float temp = bb.getBaseTemperature();
				double line = temp < 0.15f ? Double.NEGATIVE_INFINITY : 80 + (temp - 0.15) * 800;
				boolean woods = hh != null && (hh.is(net.minecraft.tags.BiomeTags.IS_FOREST) || hh.is(net.minecraft.tags.BiomeTags.IS_TAIGA) || hh.is(net.minecraft.tags.BiomeTags.IS_JUNGLE));
				boolean mountain = hh != null && (hh.is(net.minecraftforge.common.Tags.Biomes.IS_SLOPE) || hh.is(net.minecraftforge.common.Tags.Biomes.IS_PEAK));
				return new Object[] {bb, line, woods, mountain};
			});
			Biome b = (Biome) pb[0];
			if (b == null) continue;
			double fx = (si + 0.5) / DhGroundColours.SUB, fz = (sj + 0.5) / DhGroundColours.SUB;
			double y = DhGroundColours.height(t, fx, fz);
			double wx = x0 + (si + 0.5) * step, wz = z0 + (sj + 0.5) * step;
			at2.set((int) Math.floor(wx), (int) Math.floor(y) + 1, (int) Math.floor(wz));
			double line = (Double) pb[1];
			boolean woodsB = (Boolean) pb[2], mountainB = (Boolean) pb[3];
			double slope = 0;
			if (kinds[k] == DhGroundColours.STONE) {
				double gx = (DhGroundColours.height(t, fx + half, fz) - DhGroundColours.height(t, fx - half, fz)) / step;
				double gz = (DhGroundColours.height(t, fx, fz + half) - DhGroundColours.height(t, fx, fz - half)) / step;
				slope = Math.sqrt(gx * gx + gz * gz);
			}
			boolean snows = Math.abs(y - line) < 24 ? b.coldEnoughToSnow(at2) : y > line;
			if (!snows) {
				// (Fable 11-24, truth6: woods' slopes drawn as stone: in woods rock only past 2 as where it snows)
				if (woodsB && kinds[k] == DhGroundColours.STONE && slope <= 2.0) kinds[k] = DhGroundColours.GROUND;
				continue;
			}
			// (r13, Fable: a snowy beach is snow over sand, a white rim, not a sand one)
			if (kinds[k] == DhGroundColours.SAND) {
				kinds[k] = DhGroundColours.SNOW;
				continue;
			}
			if (kinds[k] == DhGroundColours.STONE && slope > 2.0) continue;
			kinds[k] = mountainB && rock(wx, wz) ? DhGroundColours.STONE : DhGroundColours.SNOW;
		}
		long c3 = cpu();
		STAGE[3].addAndGet(c3 - c2);
		for (int si = 0; si < side; si++) {
			for (int sj = 0; sj < side; sj++) {
				int id = ids[si * side + sj];
				int p = 0;
				while (p < used && palette[p] != id) p++;
				if (p == used) {
					// (more biomes than the palette holds in one tile: the last one stands for the rest)
					if (used < DhGroundColours.PALETTE) palette[used++] = (short) id;
					else p = used - 1;
				}
				int k = si * side + sj;
				int kind = kinds[k];
				if (continent.v9() && !DhGroundColours.wet(kind)) {
					int x = (int) Math.floor(x0 + (si + 0.5) * step), z = (int) Math.floor(z0 + (sj + 0.5) * step);
					kind = material(mesh, t, x, z, si, sj, step, kind);
				}
				DhGroundColours.put(codes, k, p, kind);
			}
		}
		short[] cells = t.biomes.clone();
		int n = DhGroundTile.N, mid = DhGroundColours.SUB / 2;
		for (int i = 0; i < n; i++) for (int j = 0; j < n; j++) if (cells[i * n + j] != -1) cells[i * n + j] = (short) ids[(i * DhGroundColours.SUB + mid) * side + j * DhGroundColours.SUB + mid];
		int[] caps = mesh == null || continent.v9() ? null : wonderColours(mesh, t, kinds);
		STAGE[4].addAndGet(cpu() - c3);
		return new DhGroundTile(t.tier, t.tx, t.tz, t.sea, t.floor, t.heights, cells, java.util.Arrays.copyOf(palette, used), codes, caps, t.corners,
				t.cornerFrom, t.heightFrom, t.cornerWater, t.fine, t.heightWater);
	}

	/** About 15% of a mountain's snow bare rock, in patches of some 24 blocks, by the world's place (smooth value noise). */
	static boolean rock(double x, double z) {
		double u = x / 24, v = z / 24;
		int i = (int) Math.floor(u), j = (int) Math.floor(v);
		double fu = u - i, fv = v - j;
		fu = fu * fu * (3 - 2 * fu);
		fv = fv * fv * (3 - 2 * fv);
		double a = DhGroundMeshMath.hash(i + 7001, j), b = DhGroundMeshMath.hash(i + 7002, j), c = DhGroundMeshMath.hash(i + 7001, j + 1), d = DhGroundMeshMath.hash(i + 7002, j + 1);
		return (a + (b - a) * fu) * (1 - fv) + (c + (d - c) * fu) * fv > 0.55;
	}

	/**
	 * Fable 11-24 (2 400 biome asks a tile, 15-18 us each): a world's biome asks kept across tiles and tiers, by quart and
	 * height quart, bounded (2^18 cells, a direct-mapped table: a newer ask takes an older one's cell), lock-free (one long
	 * a cell: 48 bits of the key's hash, 16 of the biome). (Until 11-24 the sea's height from tier 5 up: under land, cave biomes; now the ground's at every tier.)
	 */
	static final int CACHE_BITS = 18;
	/** The cache's size (bits); the bench tries others (cacheBits). */
	private final int cacheBits;
	private final java.util.concurrent.atomic.AtomicLongArray biomeCache;
	public static final java.util.concurrent.atomic.AtomicLong CACHE_HITS = new java.util.concurrent.atomic.AtomicLong(), CACHE_MISSES = new java.util.concurrent.atomic.AtomicLong();

	/** The bench: told of each miss (null: nobody). */
	interface Miss {
		void missed(int qx, int qy, int qz);
	}

	static volatile Miss missed;

	private int cachedBiome(int qx, int qy, int qz) {
		long h = (qx * 0x9E3779B97F4A7C15L) ^ (qz * 0xC2B2AE3D27D4EB4FL) ^ (qy * 0x165667B19E3779F9L);
		h ^= h >>> 29;
		h *= 0xBF58476D1CE4E5B9L;
		h ^= h >>> 32;
		int at = (int) (h & ((1 << cacheBits) - 1));
		long tag = h >>> 16 << 16;
		long cell = biomeCache.get(at);
		if (cell != 0 && (cell & ~0xFFFFL) == tag) {
			CACHE_HITS.incrementAndGet();
			return (int) (cell & 0xFFFF);
		}
		CACHE_MISSES.incrementAndGet();
		Miss m = missed;
		if (m != null) m.missed(qx, qy, qz);
		int id = biomes.getId(generator.getBiomeSource().getNoiseBiome(qx, qy, qz, climate).value());
		if (id >= 0 && id < 0xFFFF) biomeCache.lazySet(at, tag | id);
		return id;
	}

	/**
	 * Fable 11-24 (a climate sample 16 us, the six fields smooth over hundreds of blocks): meshClimateLerp: the sampler run on a
	 * lattice only (every `sp` samples, sp = max(16 blocks, 4 samples) apart, a ring past the tile), each sample's six values
	 * interpolated (bilinear) from it, its biome looked up from them in the parameter table (cheap). Depth goes with height:
	 * interpolated as depth + y k (vanilla's depth falls 3 over 384 blocks: k = 78.125 in the table's units) and the sample's
	 * own height taken off again. meshClimateCheck: every sample asked exactly too and the agreement counted (bench).
	 */
	private static final double DEPTH_K = 10000.0 * 3 / 384;
	/** The same, a tier. */
	public static final java.util.concurrent.atomic.AtomicLongArray CLIMATE_SAME_T = new java.util.concurrent.atomic.AtomicLongArray(16), CLIMATE_ALL_T = new java.util.concurrent.atomic.AtomicLongArray(16);
	public static final java.util.concurrent.atomic.AtomicLong CLIMATE_SAME = new java.util.concurrent.atomic.AtomicLong(), CLIMATE_ALL = new java.util.concurrent.atomic.AtomicLong(), LATTICE_ASKS = new java.util.concurrent.atomic.AtomicLong();

	private DhGroundColours.BiomeAt lerpAsk(DhGroundTile t, double x0, double z0, double step) {
		if (!(generator.getBiomeSource() instanceof net.minecraft.world.level.biome.MultiNoiseBiomeSource multi)) return null;
		// (lerpcheck 11-24: 62% / 82% agreeing with the lattice 4 samples apart however wide (256 blocks a tier 64 a cell): rivers
		// and the weirdness's edges are narrower. Now 16 blocks apart at the most, and none where a sample is wider than 8)
		int sp = (int) Math.floor(16 / step);
		// (lerpcheck3 11-24: corners 98.85% on the ice's tier 2 (16 blocks, 2 samples a cell): from 4 samples a cell only)
		if (sp < 4) return null;
		java.util.HashMap<Long, double[]> lattice = new java.util.HashMap<>();
		java.util.function.BiFunction<Integer, Integer, double[]> node = (li, lj) -> lattice.computeIfAbsent((long) li << 32 | (lj & 0xFFFFFFFFL), k -> {
			double s = li * (double) sp, r = lj * (double) sp;
			int x = (int) Math.floor(x0 + (s + 0.5) * step), z = (int) Math.floor(z0 + (r + 0.5) * step);
			int y = Math.max((int) DhGroundColours.height(t, (s + 0.5) / DhGroundColours.SUB, (r + 0.5) / DhGroundColours.SUB), sea);
			LATTICE_ASKS.incrementAndGet();
			net.minecraft.world.level.biome.Climate.TargetPoint p = climate.sample(x >> 2, y >> 2, z >> 2);
			// (lerpcheck2 11-24: 91.6-94.9% a tier with the six values interpolated, the finest worst: the fields are not linear
			// between nodes (the shifts, the folded weirdness). Now the node's own biome (exact) kept too: a cell whose four corners
			// agree takes it; one whose corners differ is asked exactly a sample at a time)
			int own = biomes.getId(multi.getNoiseBiome(p).value());
			return new double[] {p.temperature(), p.humidity(), p.continentalness(), p.erosion(), p.depth() + (y >> 2 << 2) * DEPTH_K, p.weirdness(), own};
		});
		boolean check = DhGroundConfig.meshClimateCheck();
		return (si, sj) -> {
			int li = Math.floorDiv(si, sp), lj = Math.floorDiv(sj, sp);
			double[] a = node.apply(li, lj), b = node.apply(li + 1, lj), c = node.apply(li, lj + 1), d = node.apply(li + 1, lj + 1);
			int y = Math.max((int) DhGroundColours.height(t, (si + 0.5) / DhGroundColours.SUB, (sj + 0.5) / DhGroundColours.SUB), sea);
			int x = (int) Math.floor(x0 + (si + 0.5) * step), z = (int) Math.floor(z0 + (sj + 0.5) * step);
			int id;
			if (a[6] == b[6] && a[6] == c[6] && a[6] == d[6]) id = (int) a[6];
			else {
				ASKS.incrementAndGet();
				id = cachedBiome(x >> 2, y >> 2, z >> 2);
			}
			if (check) {
				int exact = biomes.getId(generator.getBiomeSource().getNoiseBiome(x >> 2, y >> 2, z >> 2, climate).value());
				CLIMATE_ALL.incrementAndGet();
				CLIMATE_ALL_T.incrementAndGet(t.tier);
				if (exact == id) {
					CLIMATE_SAME.incrementAndGet();
					CLIMATE_SAME_T.incrementAndGet(t.tier);
				}
			}
			return id;
		};
	}

	/** The biome number at world place (wx, wz) (tile t's cells fx, fz for the height), once a quart. */
	/** The highest top block among the samples of the cell at (fx, fz) (its corners and middle; NONE where none). */
	static double cellTop(DhGroundTile t, double fx, double fz) {
		int i = Math.max(0, Math.min(DhGroundTile.N - 1, (int) Math.floor(fx))), j = Math.max(0, Math.min(DhGroundTile.N - 1, (int) Math.floor(fz)));
		return DhGroundFineSurface.maximum(t,i,j,0);
	}

	private int biomeAt(DhGroundTile t, java.util.HashMap<Long, Integer> quarts, double wx, double wz, double fx, double fz, java.util.concurrent.atomic.AtomicLong count) {
		int x = (int) Math.floor(wx), z = (int) Math.floor(wz);
		long q = (long) (x >> 2) << 32 | ((z >> 2) & 0xFFFFFFFFL);
		Integer id = quarts.get(q);
		if (id == null) {
			// (FM2-2 bench 11-24: from tier 5 up this was the sea's level for every sample, under land that is underground: deep_dark,
			// dripstone and lush caves drawn on the surface, 858 samples in 8 regions at tier 5; now the ground's height at every tier)
			// (11-25, v7 bench: on steep cells the drawn surface is up to 10-20 blocks under the real one: still 120 cave samples at
			// tier 0 on ridges; a biome asked over the ground is the surface's, under it a cave's: the highest of the cell's samples)
			int top = Math.max((int) Math.max(DhGroundColours.height(t, fx, fz), cellTop(t, fx, fz)), sea);
			if (DhGroundWater.local(t)) {
				double water = DhGroundWater.surface(t, fx, fz);
				if (!Double.isNaN(water)) top = Math.max(top, (int) Math.floor(water));
			}
			count.incrementAndGet();
			id = cachedBiome(x >> 2, top >> 2, z >> 2);
			quarts.put(q, id);
		}
		return id;
	}

	// The server holds the immutable planning grid. Predict colours here so the client never needs the seed.
	private int material(WonderMesh mesh, DhGroundTile tile, int x, int z, int i, int j, double step, int base) {
		var guide = continent.guide();
		var roads = guide.trunks();
		// surfaceY already applies the selected segment's half-width. Never paint a flyover
		// on the ground below it, or a tunnel on the ridge above it.
		int roadY = roads.surfaceY(x, z);
		if (roadY != Integer.MIN_VALUE && !roads.bridge(x, z)) {
			double gap = roadY - DhGroundColours.height(tile,(i+.5)/DhGroundColours.SUB,(j+.5)/DhGroundColours.SUB);
			if (gap <= 8 && gap >= -12) {
				if (roads.rail(x, z)) return DhGroundMaterial.BALLAST;
				TrunkSegment s = roads.nearest(x,z,8,false);
				if (s != null && s.rural()) {
					// A majority biome or the tile's peak may differ from the actual pavement quart.
					int id = cachedBiome(x >> 2, roadY >> 2, z >> 2);
					Holder<Biome> biome = biomes.getHolder(id).orElse(null);
					if (biome == null) biome = generator.getBiomeSource().getNoiseBiome(x >> 2, roadY >> 2, z >> 2, climate);
					return ruralMaterial(biome, s, x, z);
				}
				return DhGroundMaterial.ASPHALT;
			}
		}
		if (mesh != null) {
			double y = DhGroundColours.height(tile, (i + 0.5) / DhGroundColours.SUB, (j + 0.5) / DhGroundColours.SUB);
			int rgb = mesh.colour(x, z, y, step);
			if (rgb != 0) return DhGroundMaterial.rock(rgb, mesh.family(x, z), base);
		}
		if (Math.abs(guide.coast(x, z)) < 512) {
			int coast = CoastArchetype.kind(guide, x, z);
			if (coast == CoastArchetype.CAPE) return DhGroundMaterial.CAPE;
			if (coast == CoastArchetype.DELTA && base == DhGroundColours.SAND) return DhGroundMaterial.DELTA;
		}
		if (base != DhGroundColours.GROUND) return base;
		return switch (WildlandField.flower(guide.seed, x, z)) {
			case WildlandField.BLUE -> DhGroundMaterial.BLUE_FLOWERS;
			case WildlandField.DANDELION -> DhGroundMaterial.YELLOW_FLOWERS;
			case WildlandField.HEATHER -> DhGroundMaterial.HEATHER;
			default -> base;
		};
	}

	static int ruralMaterial(Holder<Biome> biome, TrunkSegment s, int x, int z) {
		var state = TrunkSurface.rural(biome, s, x, z, false).defaultBlockState();
		return DhGroundMaterial.RURAL_BASE + state.getMapColor(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).id;
	}

	// Same 32x32 sample centres as the biome pass. Use the existing RGB overlay, retaining biome IDs
	// (including water tint) and letting a later observation supersede each predicted cap independently.
	private static int[] wonderColours(WonderMesh mesh, DhGroundTile tile, int[] kinds) {
		int side = DhGroundColours.SIDE;
		double step = (double) tile.cell() / DhGroundColours.SUB;
		int x0 = tile.tx * tile.size(), z0 = tile.tz * tile.size();
		if (!mesh.intersects(x0, z0, x0 + tile.size() - 1, z0 + tile.size() - 1)) return null;
		int[] caps = null;
		for (int i = 0; i < side; i++) for (int j = 0; j < side; j++) {
			int k = i * side + j;
			if (kinds[k] >= DhGroundColours.WATER) continue;
			int x = x0 + (int) ((i + 0.5) * step), z = z0 + (int) ((j + 0.5) * step);
			double y = DhGroundColours.height(tile, (i + 0.5) / DhGroundColours.SUB, (j + 0.5) / DhGroundColours.SUB);
			int rgb = mesh.colour(x, z, y, step);
			if (rgb != 0) {
				if (caps == null) caps = new int[side * side];
				caps[k] = DhGroundTile.TRUTH_RGB | rgb;
			}
		}
		return caps;
	}

	private short ground(int x, int z, WonderMesh mesh) {
		long key = (long) x << 32 | (z & 0xFFFFFFFFL);
		Short was = heights.get(key);
		if (was != null) return was;
		int lo = surface(density, finalCached, x, z, mesh);
		if (DhGroundConfig.verifyColumnCache()) {
			COLUMNS_CHECKED.incrementAndGet();
			int direct = surface(plain, finalPlain, x, z, mesh);
			if (direct != lo) {
				COLUMNS_DIFFERENT.incrementAndGet();
				TILE_DIFFERS.get()[0] = true;
			}
		}
		if (heights.size() > HEIGHTS_KEPT) heights.clear();
		heights.put(key, (short) lo);
		return (short) lo;
	}

	private int surface(DensityFunction rough, DensityFunction fine, int x, int z, WonderMesh mesh) {
		int channel = continent.channelBed(x, z);
		if (channel != DhGroundTile.NONE) return Math.max(minY, Math.min(maxY - 1,
				continent.v9() ? continent.bankTop(x, z, channel) : channel));
		WonderMesh.Column relief = mesh == null ? null : mesh.column(x, z);
		int top = heightsBy == HEIGHTS_BASE ? base(x, z) : finer(fine, x, z, search(rough, x, z), relief);
		// FINAL was removed from the interpolated graph. Apply its union before the bank, at block precision.
		if (relief != null) top = Math.min(maxY - 1, relief.surface(top));
		return continent.bankTop(x, z, top);
	}

	/**
	 * The top solid block's y by the final density `f` (Fable 11-24): from 40 over the rough guess `from` down to 8 under it,
	 * two at a time, then to the block; the first solid from the top is the ground (a cave under it does not matter, one over
	 * the guess is not reached from below). None in that span: on down, at most 64 more; then the guess.
	 */
	/** The generator's cell height (vanilla interpolates the density linearly between y a multiple of it over the floor). */
	private static final int CELL_Y = 8;

	private static double density(DensityFunction f, int x, int y, int z) {
		return f.compute(new DensityFunction.SinglePointContext(x, y, z));
	}

	/**
	 * Blocks over the rough guess the scan starts at (up while solid, down while open, a corner at a time). (Bench 11-24: from 8
	 * over it, 0.2-0.6 ms a tile less, and 6.0% of shore land drawn as sea against 4.9: an overhang over a lower solid is missed.)
	 */
	private static final int SCAN_FROM = 24;

	private int scan(DensityFunction f, int x, int z, int from, WonderMesh.Column relief) {
		// (profile2b: the ground is mostly 0-13 over the guess. hacc_on 11-24: sample p95 3.0 against the generator with the
		// density asked a block at a time: vanilla asks it at cell corners (y a multiple of 8 over the floor) and interpolates
		// between, the column's blocks by that line. Now the same up and down the column: 8 at a time, then where the line
		// between the last solid and the first open corner crosses 0)
		int nativeStart = continent.nativeCeiling(x, z, from + SCAN_FROM);
		int start = relief == null ? nativeStart : Math.max(nativeStart, relief.ceiling());
		int hiCap = Math.min(maxY - 1, Math.max(from + 64, start)), floor = Math.max(minY + BOTTOM, from - 72);
		// FINAL is analytic above the ordinary scan. Jump over the empty part of the site envelope,
		// retaining the first interpolation corner at/above this column's cap and the native scan range.
		if (relief != null) start = Math.min(start, Math.max(nativeStart, relief.top() + CELL_Y - 1));
		int y = minY + Math.floorDiv(Math.min(hiCap, start) - minY, CELL_Y) * CELL_Y;
		double d = density(f, x, y, z);
		if (d > 0) {
			while (y + CELL_Y <= hiCap) {
				double up = density(f, x, y + CELL_Y, z);
				if (up <= 0) return cross(y, d, up, hiCap);
				y += CELL_Y;
				d = up;
			}
			return Math.min(hiCap, y);
		}
		double open = d;
		for (y -= CELL_Y; y >= floor; y -= CELL_Y) {
			// No terrain below this cap can change the visible surface.
			if (relief != null && y + CELL_Y <= relief.top()) return relief.top();
			double here = density(f, x, y, z);
			if (here > 0) return cross(y, here, open, hiCap);
			open = here;
		}
		return from;
	}

	/** The top solid block between corner y (density solid > 0) and y + CELL_Y (open <= 0), the line between them as vanilla's. */
	static int cross(int y, double solid, double open, int cap) {
		double t = solid / (solid - open);
		int top = y + (int) Math.ceil(CELL_Y * t) - 1;
		return Math.min(cap, Math.max(y, Math.min(y + CELL_Y - 1, top)));
	}


	/** Adaptive cells: a cell split where its surface is off the ground by more than this (blocks), card §3h. */
	static final double ADAPTIVE_OFF = 2.0;
	/** The server's split rule (DhGroundSplit.splitByEdges): an edge's middle this far off its straight line (blocks). */
	static final double ADAPTIVE_EDGE_OFF = 1.0;
	/** The edge rule's answers by world cell, across tiles (a tile's ring is its neighbours' own cells): at most this many. */
	private static final int SPLITS_KEPT = 200_000;
	private final ConcurrentHashMap<Long, Boolean> splits = new ConcurrentHashMap<>();
	static final java.util.concurrent.atomic.AtomicLong ADAPTIVE_TILES = new java.util.concurrent.atomic.AtomicLong(), ADAPTIVE_CELLS = new java.util.concurrent.atomic.AtomicLong();

	/** The bench (FM2-1b (b)): column (x, z) worked out afresh (no cache), as ground() does. */
	int groundFresh(int x, int z) {
		try (TerrainWorldScope scope = TerrainWorldSnapshot.bind(terrain)) {
			return surface(density, finalCached, x, z, continent.wonders());
		}
	}

	/** Seeded scan: further than this from its seed, the full search is asked instead (blocks). */
	static final int SEED_GUARD = 16;

	/** The bench (FM2-1b (b)): column (x, z) by the final density's scan from `seed` (no rough search), uncached. */
	int groundSeeded(int x, int z, int seed) {
		if (continent.refine(x, z)) return groundFresh(x, z);
		try (TerrainWorldScope scope = TerrainWorldSnapshot.bind(terrain)) {
		if (finalCached == null || seed == DhGroundTile.NONE) return groundFresh(x, z);
		// (the rough density still solid where the scan would start: the ground is higher than the seed (a ravine's floor at both
		// ends of an edge, the land between): the full search's answer; bench seeded3 11-25)
		if (density.compute(new DensityFunction.SinglePointContext(x, Math.min(maxY - 1, seed + SCAN_FROM), z)) > 0) return groundFresh(x, z);
		int r = scan(finalCached, x, z, seed, null);
		// (far from its seed: a different surface (a river's bed by its bank, a ledge): the full search's answer)
		return Math.abs(r - seed) > SEED_GUARD ? groundFresh(x, z) : r;
		}
	}

	/** The bench (corner sampling prototype): column (x, z)'s top solid block as this maker has heights, cached as tiles are. */
	int heightAt(int x, int z) {
		try (TerrainWorldScope scope = TerrainWorldSnapshot.bind(terrain)) {
			return ground(x, z, continent.wonders());
		}
	}

	/** The generator's own top solid block (fluids not counted), or NONE where the world's bottom is open. */
	private int base(int x, int z) {
		int y = generator.getBaseHeight(x, z, net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR_WG, heightAccessor, random) - 1;
		return y <= minY + BOTTOM ? DhGroundTile.NONE : y;
	}

	private static boolean solid(DensityFunction f, int x, int y, int z) {
		return f.compute(new DensityFunction.SinglePointContext(x, y, z)) > 0;
	}


	/** The top solid block's y of column (x, z) by halving (`f`: with or without the column cache), or NONE. */
	private int search(DensityFunction f, int x, int z) {
		int lo = minY, hi = maxY - 1;
		if (!(f.compute(new DensityFunction.SinglePointContext(x, minY + BOTTOM, z)) > 0)) return DhGroundTile.NONE;
		// (to the block: the top solid one; 11-24, it stopped 2 short)
		while (hi - lo > 1) {
			int m = (lo + hi) >> 1;
			if (f.compute(new DensityFunction.SinglePointContext(x, m, z)) > 0) lo = m;
			else hi = m;
		}
		return lo;
	}
}

