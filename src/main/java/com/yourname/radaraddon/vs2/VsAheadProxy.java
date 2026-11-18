package com.yourname.radaraddon.vs2;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.material.FluidState;

/**
 * VSPEED-2: the ground of a column that is not there, worked out from the world's generator alone, on a thread of its
 * own. One per world; everything it holds is the generator's own unchanging data (what the game's own generation
 * threads read side by side), and it never asks the world for a chunk.
 * <p>
 * Two ways, the cheap one first. (1) Is there any ground at the height the hull can come down to? The generator makes
 * its ground by interpolating a density between corners 4 apart and 8 high; a cell whose corners are all not above
 * nought holds no ground. Asked at nine corners of the column at three heights there: a few milliseconds, whatever
 * the ground below is like. If there is none, everything from there up is empty, which is all a ship flying well over
 * the ground needs. (2) When the hull can come down to that height: the generator's own noise step is run
 * for a chunk of our own that belongs to no world (as the game runs it when it makes the chunk, a few milliseconds,
 * without the structures' shaping of the ground), and its blocks are read off: stone, water, lava, air. No surface,
 * no caves' carvers, no trees, no buildings: the shape of the ground, not its dress. Any other kind of generator
 * (a flat world, a mod's) is asked the second way only.
 */
public final class VsAheadProxy {
	private final ChunkGenerator generator;
	private final RandomState random;
	private final DensityFunction density;
	private final Registry<Biome> biomes;
	private final ServerLevel heights;
	private final VsNoStructures none;
	private final int minY, maxY, sea, top;

	public VsAheadProxy(ServerLevel level) {
		generator = level.getChunkSource().getGenerator();
		random = level.getChunkSource().randomState();
		density = generator instanceof NoiseBasedChunkGenerator ? random.router().finalDensity() : null;
		biomes = level.registryAccess().registryOrThrow(Registries.BIOME);
		// (only its heights are read: unchanging numbers of the dimension)
		heights = level;
		none = new VsNoStructures(level, level.getServer().getWorldData().worldGenOptions());
		minY = level.getMinBuildHeight();
		maxY = level.getMaxBuildHeight();
		sea = generator.getSeaLevel();
		top = (maxY - 1) >> 4;
	}

	public int topSection() {
		return top;
	}

	public int bottomSection() {
		return minY >> 4;
	}

	/** The sections of column (cx, cz) from `low` up, the sections from `have` up being held already (have > top: none). */
	public VsAheadColumn column(int cx, int cz, int low, int have, int margin) {
		long began = System.nanoTime();
		try {
			low = Math.max(low, minY >> 4);
			int upTo = Math.min(have - 1, top);
			if (density != null && clearFrom(cx, cz, (low << 4) - margin)) return new VsAheadColumn(cx, cz, low, low, new byte[0][], false, System.nanoTime() - began);
			ProtoChunk chunk = new ProtoChunk(new ChunkPos(cx, cz), UpgradeData.EMPTY, heights, biomes, null);
			generator.fillFromNoise(Runnable::run, Blender.empty(), random, none, chunk).join();
			// from the top down: the first section that holds anything ends the empty ones
			int firstEmpty = top + 1;
			while (firstEmpty - 1 >= low && chunk.getSection(chunk.getSectionIndexFromSectionY(firstEmpty - 1)).hasOnlyAir()) firstEmpty--;
			int n = Math.max(0, Math.min(firstEmpty - 1, upTo) - low + 1);
			byte[][] dense = new byte[n][];
			for (int i = 0; i < n; i++) dense[i] = kinds(chunk.getSection(chunk.getSectionIndexFromSectionY(low + i)));
			return new VsAheadColumn(cx, cz, low, firstEmpty, dense, false, System.nanoTime() - began);
		} catch (Throwable t) {
			VsTerrainAhead.complain("working out the ground of column " + cx + " " + cz, t);
			return new VsAheadColumn(cx, cz, low, top + 1, new byte[0][], true, System.nanoTime() - began);
		}
	}

	/**
	 * Is the column free of ground from the height y up? (See the class.) Asked at nine corners, at the generator's own
	 * cell heights just under and over y, and one cell higher: ground stands on ground, so air at those three heights
	 * with air over it is air all the way up but for an overhang more than a cell thick that begins higher still, which
	 * the margin under y is for. The sea is ground here: a ship is borne by it.
	 */
	private boolean clearFrom(int cx, int cz, int y) {
		if (y <= sea) return false;
		int y0 = Math.max(minY, (y & ~7));
		for (int i = 0; i <= 2; i++) {
			for (int j = 0; j <= 2; j++) {
				int x = (cx << 4) + 8 * i, z = (cz << 4) + 8 * j;
				if (solid(x, y0, z) || solid(x, y0 + 8, z) || solid(x, y0 + 16, z)) return false;
			}
		}
		return true;
	}

	private boolean solid(int x, int y, int z) {
		return density.compute(new DensityFunction.SinglePointContext(x, y, z)) > 0;
	}

	/** A section's 4096 kinds, or its one kind. */
	private static byte[] kinds(LevelChunkSection section) {
		if (section.hasOnlyAir()) return new byte[]{VsAheadColumn.AIR};
		byte[] out = new byte[4096];
		byte first = -1;
		boolean same = true;
		for (int y = 0; y < 16; y++) {
			for (int z = 0; z < 16; z++) {
				for (int x = 0; x < 16; x++) {
					BlockState state = section.getBlockState(x, y, z);
					byte kind;
					if (state.isAir()) kind = VsAheadColumn.AIR;
					else {
						FluidState fluid = state.getFluidState();
						kind = fluid.isEmpty() || !state.getCollisionShape(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, net.minecraft.core.BlockPos.ZERO).isEmpty() ? VsAheadColumn.SOLID
								: fluid.is(FluidTags.LAVA) ? VsAheadColumn.LAVA : VsAheadColumn.WATER;
					}
					out[x + 16 * z + 256 * y] = kind;
					if (first < 0) first = kind;
					else if (kind != first) same = false;
				}
			}
		}
		return same ? new byte[]{first} : out;
	}
}
