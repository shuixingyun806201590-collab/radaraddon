package com.yourname.radaraddon.airc.game;

import com.yourname.radaraddon.airc.AircGrid;
import com.yourname.radaraddon.airc.AircSegmenter;
import com.yourname.radaraddon.world.LoadedBlocks;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

import java.util.BitSet;

/**
 * AIRC-3: reads a ship's blocks into the air-chamber bitmap, a few sections of 16 x 16 x 16 a tick. Only chunks that are loaded
 * are read (never loaded for this); a chunk that is not there fails the scan, which is tried again later. The blocks are first
 * marked in a coarse map over the ship's chunks, then the bitmap is cut to the watertight blocks actually found.
 */
public final class AircScan {
	public static final int WORKING = 0, DONE = 1, FAILED = 2, EMPTY = 3, TOO_BIG = 4;
	private final long[] chunks;
	private final int minCx, minCz, sizeX, sizeZ, minSection, sections;
	private final long maxCells;
	private BitSet solid;
	/** Blocks that hold water out and can be seen through (glass, a door): shipyard x y z of each, when asked for (the client draws the water behind them). */
	private final it.unimi.dsi.fastutil.ints.IntArrayList clear;
	static final int MOST_CLEAR = 8192;
	/** Blocks that hold water out but do not fill their cell (a shut door, a slab, a panel): shipyard x y z of each, when asked for (the client draws the water of the room beside them up to them). */
	private final it.unimi.dsi.fastutil.ints.IntArrayList part;
	private int chunkAt, sectionAt, state = WORKING;
	private int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
	private AircGrid grid;

	public AircScan(Level level, long[] chunks, long maxCells) {
		this.chunks = chunks;
		this.clear = level.isClientSide ? new it.unimi.dsi.fastutil.ints.IntArrayList() : null;
		this.part = level.isClientSide ? new it.unimi.dsi.fastutil.ints.IntArrayList() : null;
		this.maxCells = Math.min(maxCells, AircSegmenter.MAX_CELLS);
		int ax = Integer.MAX_VALUE, az = Integer.MAX_VALUE, bx = Integer.MIN_VALUE, bz = Integer.MIN_VALUE;
		for (long c : chunks) {
			int cx = ChunkPos.getX(c), cz = ChunkPos.getZ(c);
			ax = Math.min(ax, cx);
			az = Math.min(az, cz);
			bx = Math.max(bx, cx);
			bz = Math.max(bz, cz);
		}
		minCx = ax;
		minCz = az;
		sizeX = chunks.length == 0 ? 0 : (bx - ax + 1) * 16;
		sizeZ = chunks.length == 0 ? 0 : (bz - az + 1) * 16;
		minSection = level.getMinSection();
		sections = level.getMaxSection() - minSection;
		long coarse = (long) sizeX * sizeZ * sections * 16L;
		if (chunks.length == 0) state = EMPTY;
		else if (coarse > 8L * this.maxCells) state = TOO_BIG;
	}

	public int state() {
		return state;
	}

	/** The bitmap, once the state is DONE. */
	public AircGrid grid() {
		return grid;
	}

	/** The see-through watertight blocks found (x y z of each), or null when they were not asked for. */
	public int[] clear() {
		return clear == null ? null : clear.toIntArray();
	}

	/** The watertight blocks that do not fill their cells (x y z of each), or null when they were not asked for. */
	public int[] part() {
		return part == null ? null : part.toIntArray();
	}

	private static boolean fills(net.minecraft.world.level.block.state.BlockState block) {
		try {
			return block.isCollisionShapeFullBlock(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, net.minecraft.core.BlockPos.ZERO);
		} catch (RuntimeException e) {
			return true;
		}
	}

	/** Goes on for about so many blocks; returns the state. */
	public int step(Level level, AircWatertight rule, long budget) {
		if (state != WORKING) return state;
		if (solid == null) solid = new BitSet();
		while (budget > 0 && chunkAt < chunks.length) {
			long key = chunks[chunkAt];
			int cx = ChunkPos.getX(key), cz = ChunkPos.getZ(key);
			LevelChunk chunk = LoadedBlocks.chunk(level, cx, cz);
			if (chunk == null) return state = FAILED;
			LevelChunkSection[] all = chunk.getSections();
			for (; sectionAt < all.length && budget > 0; sectionAt++) {
				LevelChunkSection section = all[sectionAt];
				budget -= 16;
				if (section == null || section.hasOnlyAir()) continue;
				int baseX = (cx - minCx) * 16, baseZ = (cz - minCz) * 16, baseY = sectionAt * 16;
				for (int y = 0; y < 16; y++) {
					for (int z = 0; z < 16; z++) {
						for (int x = 0; x < 16; x++) {
							net.minecraft.world.level.block.state.BlockState block = section.getBlockState(x, y, z);
							if (!rule.solid(block)) continue;
							int gx = baseX + x, gy = baseY + y, gz = baseZ + z;
							if (part != null && part.size() < 3 * MOST_CLEAR && !fills(block)) {
								part.add(cx * 16 + x);
								part.add((minSection + sectionAt) * 16 + y);
								part.add(cz * 16 + z);
							}
							// (glass and panes only: a model block that happens not to occlude, a radio set, a door, got a box of water drawn
							// round it where it stood in a flooded cabin: seen in the user's game)
							if (clear != null && clear.size() < 3 * MOST_CLEAR && (block.getBlock() instanceof net.minecraft.world.level.block.AbstractGlassBlock || block.getBlock() instanceof net.minecraft.world.level.block.IronBarsBlock)) {
								clear.add(cx * 16 + x);
								clear.add((minSection + sectionAt) * 16 + y);
								clear.add(cz * 16 + z);
							}
							solid.set(gx + sizeX * (gz + sizeZ * gy));
							if (gx < x0) x0 = gx;
							if (gx > x1) x1 = gx;
							if (gy < y0) y0 = gy;
							if (gy > y1) y1 = gy;
							if (gz < z0) z0 = gz;
							if (gz > z1) z1 = gz;
						}
					}
				}
				budget -= 4096;
			}
			if (sectionAt < all.length) return state;
			sectionAt = 0;
			chunkAt++;
		}
		if (chunkAt < chunks.length) return state;
		if (x1 < x0) return state = EMPTY;
		long cells = (long) (x1 - x0 + 1 + 2 * AircGrid.PAD) * (y1 - y0 + 1 + 2 * AircGrid.PAD) * (z1 - z0 + 1 + 2 * AircGrid.PAD);
		if (cells > maxCells) return state = TOO_BIG;
		// block coordinates of the coarse map's corner
		int bx = minCx * 16, by = minSection * 16, bz = minCz * 16;
		AircGrid g = AircGrid.ofBounds(bx + x0, by + y0, bz + z0, bx + x1, by + y1, bz + z1);
		for (int i = solid.nextSetBit(0); i >= 0; i = solid.nextSetBit(i + 1)) {
			int gx = i % sizeX, t = i / sizeX, gz = t % sizeZ, gy = t / sizeZ;
			g.setBlock(bx + gx, by + gy, bz + gz, true);
		}
		solid = null;
		grid = g;
		return state = DONE;
	}
}
