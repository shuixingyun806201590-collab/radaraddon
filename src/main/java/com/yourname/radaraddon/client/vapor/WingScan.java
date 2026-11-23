package com.yourname.radaraddon.client.vapor;

import com.mojang.logging.LogUtils;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.slf4j.Logger;

import java.util.Collection;
import java.util.List;

/**
 * VAPOR-1 card §3.3 steps 1, 2 and 8: fills a {@link WingGrid} from the client level's shipyard blocks, sliced across ticks
 * (at most {@link #BUDGET_NANOS} a tick for all ships together), then runs {@link WingExtract}. Reads only chunks the client
 * already has; never creates block entities; shapes from {@code getShape(level, pos).toAabbs()}, never block ids (no Copycats /
 * CopyFox types). Client thread only.
 */
public final class WingScan {
	static final Logger LOG = LogUtils.getLogger();
	static final long BUDGET_NANOS = 300_000L;
	static final int MAX_SIDE = 96, MAX_VOLUME = 150_000, RESCAN_TICKS = 200;
	private static final BlockPos.MutableBlockPos POS = new BlockPos.MutableBlockPos();
	private static boolean shapeFailureLogged;

	private WingScan() {}

	/** Starts a scan when the ship's bounds changed, it was never scanned, or its periodic re-scan is due. */
	static void track(Object ship, WingScanEntry e, long now) {
		e.seenTick = now;
		AABB b = VsPhysics.localBounds(ship);
		if (b == null) return;
		int x0 = (int) Math.floor(b.minX), y0 = (int) Math.floor(b.minY), z0 = (int) Math.floor(b.minZ);
		// VS bounds' max may be inclusive or exclusive; one extra empty layer costs nothing, a missing one cuts the ship.
		int sx = (int) Math.floor(b.maxX) + 1 - x0, sy = (int) Math.floor(b.maxY) + 1 - y0, sz = (int) Math.floor(b.maxZ) + 1 - z0;
		boolean moved = !e.boundsKnown || x0 != e.minX || y0 != e.minY || z0 != e.minZ || sx != e.sx || sy != e.sy || sz != e.sz;
		if (moved) {
			e.boundsKnown = true;
			e.minX = x0; e.minY = y0; e.minZ = z0; e.sx = sx; e.sy = sy; e.sz = sz;
			e.tooBig = sx > MAX_SIDE || sy > MAX_SIDE || sz > MAX_SIDE || (long) sx * sy * sz > MAX_VOLUME;
			e.grid = null;
			e.swapped = e.swapPending = false;
			e.previousBlocks = 0;
			if (e.tooBig) {
				e.geometry = WingGeometry.NONE;
				e.doneTick = now;
				return;
			}
			start(e);
			return;
		}
		if (!e.scanning() && !e.tooBig && e.geometry != null && (e.swapPending || now - e.doneTick >= RESCAN_TICKS)) start(e);
	}

	static void start(WingScanEntry e) {
		e.grid = new WingGrid(e.sx, e.sy, e.sz);
		e.cursor = 0;
		e.blocks = 0;
		e.missingChunks = 0;
		e.scanNanos = 0;
		e.maxTickNanos = 0;
		e.scanTicks = 0;
	}

	/** Advances the scans in progress within this tick's budget; finished ones are extracted. */
	static void work(ClientLevel level, Collection<WingScanEntry> entries, long now) {
		long deadline = System.nanoTime() + BUDGET_NANOS;
		for (WingScanEntry e : entries) {
			if (!e.scanning()) continue;
			if (System.nanoTime() >= deadline) return;
			long t0 = System.nanoTime();
			boolean done = fill(level, e, deadline);
			long spent = System.nanoTime() - t0;
			e.scanNanos += spent;
			e.maxTickNanos = Math.max(e.maxTickNanos, spent);
			e.scanTicks++;
			if (done) finish(e, now);
		}
	}

	private static boolean fill(ClientLevel level, WingScanEntry e, long deadline) {
		int total = e.sx * e.sy * e.sz;
		LevelChunk chunk = null;
		int chunkX = Integer.MIN_VALUE, chunkZ = Integer.MIN_VALUE;
		while (e.cursor < total) {
			if ((e.cursor & 7) == 0 && System.nanoTime() >= deadline) return false;
			int i = e.cursor++;
			int lx = i % e.sx, lz = (i / e.sx) % e.sz, ly = i / (e.sx * e.sz);
			int x = e.minX + lx, y = e.minY + ly, z = e.minZ + lz;
			if (x >> 4 != chunkX || z >> 4 != chunkZ) {
				chunkX = x >> 4;
				chunkZ = z >> 4;
				chunk = level.hasChunk(chunkX, chunkZ) ? level.getChunk(chunkX, chunkZ) : null;
				if (chunk == null) e.missingChunks++;
			}
			if (chunk == null || level.isOutsideBuildHeight(y)) continue;
			POS.set(x, y, z);
			BlockState state = chunk.getBlockState(POS);
			if (state.isAir()) continue;
			VoxelShape shape;
			try {
				shape = state.getShape(level, POS);
			} catch (RuntimeException ex) {
				// Card §3.3.2: a block whose shape throws counts as a full block when it blocks motion.
				if (!shapeFailureLogged) {
					shapeFailureLogged = true;
					LOG.warn("[VAPOR] getShape failed for {} at {}, using blocksMotion()", state, POS, ex);
				}
				if (state.blocksMotion()) { e.grid.addFull(lx, ly, lz); e.blocks++; }
				continue;
			}
			if (shape.isEmpty()) continue;
			List<AABB> boxes = shape.toAabbs();
			for (int k = 0; k < boxes.size(); k++) {
				AABB a = boxes.get(k);
				e.grid.addBox(lx, ly, lz, a.minX, a.minY, a.minZ, a.maxX, a.maxY, a.maxZ);
			}
			e.blocks++;
		}
		return true;
	}

	static void finish(WingScanEntry e, long now) {
		WingGrid grid = e.grid;
		e.grid = null;
		e.lastGrid = grid;
		e.version++;
		e.doneTick = now;
		e.lastScanMs = e.scanNanos / 1e6;
		e.lastMaxTickMs = e.maxTickNanos / 1e6;
		e.lastScanTicks = e.scanTicks;
		e.lastBlocks = e.blocks;
		e.lastMissingChunks = e.missingChunks;
		long hash = grid.hash();
		if (e.geometry != null && hash == e.hash && !e.swapPending) return;
		if (e.geometry != null && !e.geometry.isEmpty() && e.blocks * 2 < e.previousBlocks && !e.swapPending) {
			// Same bounds (else the scan would have restarted) but half the blocks gone: the client is still (re)loading the
			// ship's chunks, not a changed aircraft. Keep the wings; the next periodic scan tries again.
			LOG.info("[VAPOR] scan ship {} found {} of {} blocks with unchanged bounds; kept the previous wings", e.id, e.blocks, e.previousBlocks);
			return;
		}
		long t0 = System.nanoTime();
		boolean swap = e.swapPending ? !e.swapped : e.swapped;
		e.swapPending = false;
		WingGeometry g = WingExtract.extract(grid, swap);
		e.swapped = swap;
		e.previousBlocks = e.blocks;
		e.lastExtractMs = (System.nanoTime() - t0) / 1e6;
		e.hash = hash;
		e.geometry = g;
		LOG.info("[VAPOR] scan ship {} size {}x{}x{} blocks={} {} ms over {} ticks (max {} ms/tick) extract {} ms missingChunks={} -> {}",
				e.id, e.sx, e.sy, e.sz, e.blocks, fmt(e.lastScanMs), e.lastScanTicks, fmt(e.lastMaxTickMs), fmt(e.lastExtractMs),
				e.missingChunks, describe(g));
	}

	static String describe(WingGeometry g) {
		if (g == null) return "scanning";
		if (g.isEmpty()) return "no wing (cells x/y/z " + g.wingCells[0] + "/" + g.wingCells[1] + "/" + g.wingCells[2] + ")";
		StringBuilder s = new StringBuilder("normal ").append(axis(g.normalAxis)).append(" chord ").append(axis(g.chordAxis))
				.append(" span ").append(axis(g.spanAxis)).append(" cells x/y/z ").append(g.wingCells[0]).append('/')
				.append(g.wingCells[1]).append('/').append(g.wingCells[2]);
		for (WingPanel p : g.panels) {
			if (p == null) continue;
			s.append(p.side == WingPanel.LEFT ? " L" : " R").append(" area ").append(p.area()).append(" strips ").append(p.strips.length)
					.append(" tip ").append(fmt(p.tip.span));
		}
		return s.toString();
	}

	static String axis(int a) { return a == 0 ? "x" : a == 1 ? "y" : a == 2 ? "z" : "-"; }

	static String fmt(double v) { return String.format(java.util.Locale.ROOT, "%.2f", v); }
}
