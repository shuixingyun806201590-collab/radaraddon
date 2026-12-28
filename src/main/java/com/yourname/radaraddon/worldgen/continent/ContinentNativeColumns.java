package com.yourname.radaraddon.worldgen.continent;

import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.NoiseSettings;
import net.minecraft.world.level.levelgen.RandomState;

import java.util.LinkedHashMap;
import java.util.Arrays;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Predicate;

/**
 * Exact OCEAN_FLOOR_WG and WORLD_SURFACE_WG columns with detached vanilla noise buffers.
 * The caller binds its immutable terrain snapshot.
 * Each thread owns a bounded LRU of noise buffers; no NoiseChunk, interpolator or aquifer is shared between threads.
 */
public final class ContinentNativeColumns {
	static final int BUFFER_CAPACITY = 64;
	private static final Predicate<BlockState> SOLID = Heightmap.Types.OCEAN_FLOOR_WG.isOpaque();
	private static final Predicate<BlockState> SURFACE = Heightmap.Types.WORLD_SURFACE_WG.isOpaque();
	private final NoiseGeneratorSettings settings;
	private final RandomState state;
	private final NoiseSettings range;
	private final Aquifer.FluidPicker fluids;
	private final int cells, span, missing;
	private final boolean batchCell, evenGrid;
	private final boolean lastCellOnly;
	private final AtomicLong builds = new AtomicLong();
	// The static value class and suppliers deliberately do not retain this object or its ThreadLocal key.
	private final ThreadLocal<Buffers> buffers;

	public ContinentNativeColumns(NoiseGeneratorSettings settings, RandomState state, LevelHeightAccessor height) {
		this(settings, state, height, true);
	}

	/** Dense grids benefit from computing the whole interpolation cell; sparse searches only need the requested column. */
	public ContinentNativeColumns(NoiseGeneratorSettings settings, RandomState state, LevelHeightAccessor height, boolean batchCell) {
		this(settings, state, height, batchCell, false, false);
	}

	/**
	 * Widely spaced searches have no neighbouring columns to amortize a 16-block buffer.
	 * Use the same one-cell horizontal extent as vanilla getBaseColumn, while retaining
	 * the exact shared floor/surface descent and per-thread ownership. Only the current
	 * cell is retained: sparse callers already memoize the resulting height pair.
	 */
	public static ContinentNativeColumns singleCell(NoiseGeneratorSettings settings, RandomState state, LevelHeightAccessor height) {
		return new ContinentNativeColumns(settings, state, height, false, true, false);
	}

	/** Batch the 9x9 grid of even coordinates and the far chunk edges. Other queries remain exact. */
	public static ContinentNativeColumns evenAndEdgeGrid(NoiseGeneratorSettings settings, RandomState state, LevelHeightAccessor height) {
		return new ContinentNativeColumns(settings, state, height, true, false, true);
	}

	private ContinentNativeColumns(NoiseGeneratorSettings settings, RandomState state, LevelHeightAccessor height,
			boolean batchCell, boolean singleCell, boolean grid) {
		this.batchCell = batchCell;
		this.lastCellOnly = singleCell;
		this.settings = Objects.requireNonNull(settings, "noise settings");
		this.state = Objects.requireNonNull(state, "random state");
		range = settings.noiseSettings().clampToHeightAccessor(Objects.requireNonNull(height, "height accessor"));
		int width = range.getCellWidth();
		// The supported overworld recipe uses width 4. For other widths, never combine cells across an aquifer chunk.
		cells = !singleCell && 16 % width == 0 ? 16 / width : 1;
		span = cells * width;
		evenGrid = grid && width == 4 && span == 16;
		// Completed grid jobs already have a separate chunk-result cache. Keep only a small
		// working set of heavy native graphs on each worker. Neither supplier captures this.
		buffers = evenGrid ? ThreadLocal.withInitial(() -> new Buffers(4))
				: ThreadLocal.withInitial(() -> new Buffers(BUFFER_CAPACITY));
		missing = height.getMinBuildHeight() - 1;
		int sea = settings.seaLevel();
		Aquifer.FluidStatus lava = new Aquifer.FluidStatus(-54, Blocks.LAVA.defaultBlockState());
		Aquifer.FluidStatus fluid = new Aquifer.FluidStatus(sea, settings.defaultFluid());
		// Match the vanilla picker everywhere except the open V9 sea. Also used by detached,
		// untransformed workers. The live NoiseChunk handles pressure barriers as well.
		ContinentOcean ocean = ContinentOcean.from(state);
		fluids = (x, y, z) -> {
			if (y >= Math.min(-54, sea)) return fluid;
			ContinentShaping.Bed bed = ocean == null ? null : ocean.at(x, z);
			return bed != null && y > bed.high() ? fluid : lava;
		};
	}

	/** Native OCEAN_FLOOR_WG height (first air above solid), for an already reviewed detached recipe.
	 * The owner must bind the same immutable terrain snapshot on every call. */
	public int floorHeight(int x, int z) { return top(x, z) + 1; }
	/** Native WORLD_SURFACE_WG height, sampled in the same descent as the solid floor. */
	public int surfaceHeight(int x, int z) { return sample(x, z, true) + 1; }

	int top(int x, int z) {
		return sample(x, z, false);
	}

	private int sample(int x, int z, boolean surface) {
		if (Math.floorDiv(range.height(), range.getCellHeight()) <= 0) return missing;
		int bx = Math.floorDiv(x, span), bz = Math.floorDiv(z, span);
		Buffers local = buffers.get();
		Long key = local.keyFor(((long) bx << 32) | (bz & 0xffffffffL));
		try {
			Buffer buffer = local.get(key);
			if (buffer == null) {
				if (lastCellOnly) local.clear();
				builds.incrementAndGet();
				buffer = new Buffer(cells, bx * span, bz * span, range, settings, state, fluids, missing);
				local.put(key, buffer);
			}
			return buffer.top(x, z, surface, batchCell, evenGrid);
		} catch (RuntimeException | Error failure) {
			// A density/feature failure may leave a half-written slice or fillingCell=true. Never reuse that state.
			local.remove(key);
			throw failure;
		}
	}

	long builds() { return builds.get(); }
	int bufferCount() { return buffers.get().size(); }

	private static final class Buffers extends LinkedHashMap<Long, Buffer> {
		private final int capacity;
		private Long lastKey;
		Buffers(int capacity) {
			super(16, .75f, true);
			this.capacity = capacity;
		}
		Long keyFor(long key) {
			if (lastKey == null || lastKey.longValue() != key) lastKey = key;
			return lastKey;
		}
		@Override protected boolean removeEldestEntry(Map.Entry<Long, Buffer> entry) { return size() > capacity; }
	}

	private static final class Buffer {
		private ContinentNoiseChunk noise;
		private int remainingCells;
		private final BlockState defaultBlock;
		private final int x0, z0, width, height, span, minCellY, countY, missing;
		private final int[] tops, surfaces;
		private int cellX = -1;

		Buffer(int cells, int x, int z, NoiseSettings range, NoiseGeneratorSettings settings,
				RandomState state, Aquifer.FluidPicker fluids, int missing) {
			x0 = x;
			z0 = z;
			width = range.getCellWidth();
			height = range.getCellHeight();
			span = cells * width;
			remainingCells = cells * cells;
			tops = new int[span * span];
			Arrays.fill(tops, Integer.MIN_VALUE);
			surfaces = new int[span * span];
			Arrays.fill(surfaces, Integer.MIN_VALUE);
			minCellY = Math.floorDiv(range.minY(), height);
			countY = Math.floorDiv(range.height(), height);
			this.missing = missing;
			defaultBlock = settings.defaultBlock();
			noise = new ContinentNoiseChunk(cells, state, x, z, range, settings, fluids);
			// Keep one interpolation session for this buffer's lifetime. Reinitializing resets CacheOnce's counter.
			noise.initializeForFirstCellX();
		}

		int top(int x, int z, boolean surface, boolean batchCell, boolean grid) {
			int lx = x - x0, lz = z - z0, index = lx * span + lz;
			if (tops[index] != Integer.MIN_VALUE && surfaces[index] != Integer.MIN_VALUE)
				return surface ? surfaces[index] : tops[index];
			int cx = Math.floorDiv(lx, width), cz = Math.floorDiv(lz, width);
			if (batchCell && (!grid || (onGrid(lx) && onGrid(lz)))) {
				fill(cx, cz, grid);
				// Dense mode always resolves the entire cell on its first miss. Once all
				// cells are complete, keep both height arrays in the LRU but let the
				// much larger interpolators and aquifer go. Sparse/grid queries can
				// still need individual columns, so never count them as full cells.
				if (!grid && --remainingCells == 0) noise = null;
			} else fillColumn(lx, lz);
			return surface ? surfaces[index] : tops[index];
		}

		private void fillColumn(int lx, int lz) {
			selectX(Math.floorDiv(lx, width));
			int cz = Math.floorDiv(lz, width), index = lx * span + lz;
			for (int cy = countY - 1; cy >= 0; cy--) {
				noise.selectCellYZ(cy, cz);
				for (int iy = height - 1; iy >= 0; iy--) {
					int y = (minCellY + cy) * height + iy;
					noise.updateForY(y, iy / (double) height);
					noise.updateForX(x0 + lx, (lx % width) / (double) width);
					noise.updateForZ(z0 + lz, (lz % width) / (double) width);
					BlockState block = noise.state();
					if (block == null) block = defaultBlock;
					if (surfaces[index] == Integer.MIN_VALUE && SURFACE.test(block)) surfaces[index] = y;
					if (tops[index] == Integer.MIN_VALUE && SOLID.test(block)) tops[index] = y;
					if (tops[index] != Integer.MIN_VALUE && surfaces[index] != Integer.MIN_VALUE) return;
				}
			}
			if (tops[index] == Integer.MIN_VALUE) tops[index] = missing;
			if (surfaces[index] == Integer.MIN_VALUE) surfaces[index] = missing;
		}

		private static boolean onGrid(int local) {
			return (local & 1) == 0 || local == 15;
		}

		// The fourth cell also needs offset 3 (block 15), in addition to offsets 0 and 2.
		private static int offset(int i, boolean grid) {
			return grid ? Math.min(i * 2, 3) : i;
		}

		private void fill(int cx, int cz, boolean grid) {
			selectX(cx);
			int nx = grid ? (cx == 3 ? 3 : 2) : width;
			int nz = grid ? (cz == 3 ? 3 : 2) : width;
			int left = 2 * nx * nz;
			// selectCellYZ still computes the same cell density. Only visit the columns in this
			// batch during the descent, retaining aquifers and both original predicates.
			for (int cy = countY - 1; cy >= 0; cy--) {
				noise.selectCellYZ(cy, cz);
				for (int iy = height - 1; iy >= 0; iy--) {
					int y = (minCellY + cy) * height + iy;
					noise.updateForY(y, iy / (double) height);
					for (int sx = 0; sx < nx; sx++) {
						int ix = offset(sx, grid);
						int lx = cx * width + ix;
						noise.updateForX(x0 + lx, ix / (double) width);
						for (int sz = 0; sz < nz; sz++) {
							int iz = offset(sz, grid);
							int lz = cz * width + iz, index = lx * span + lz;
							if (tops[index] != Integer.MIN_VALUE && surfaces[index] != Integer.MIN_VALUE) continue;
							noise.updateForZ(z0 + lz, iz / (double) width);
							BlockState block = noise.state();
							if (block == null) block = defaultBlock;
							if (surfaces[index] == Integer.MIN_VALUE && SURFACE.test(block)) {
								surfaces[index] = y;
								left--;
							}
							if (tops[index] == Integer.MIN_VALUE && SOLID.test(block)) {
								tops[index] = y;
								left--;
							}
							if (left == 0) return;
						}
					}
				}
			}
			// Leave skipped columns uncached so off-grid queries use the exact single-column path.
			for (int sx = 0; sx < nx; sx++) for (int sz = 0; sz < nz; sz++) {
				int index = (cx * width + offset(sx, grid)) * span + cz * width + offset(sz, grid);
				if (tops[index] == Integer.MIN_VALUE) tops[index] = missing;
				if (surfaces[index] == Integer.MIN_VALUE) surfaces[index] = missing;
			}
		}

		private void selectX(int target) {
			if (target == cellX) return;
			if (target == cellX + 1) {
				if (cellX >= 0) noise.swapSlices();
				noise.advanceCellX(target);
			} else {
				// advance fills slice1 at first+index+1. Rebuild both endpoints for backwards or skipped cells.
				// target=0 deliberately uses -1 to fill the first slice, then restores the correct block origin.
				noise.advanceCellX(target - 1);
				noise.swapSlices();
				noise.advanceCellX(target);
			}
			cellX = target;
		}
	}
}
