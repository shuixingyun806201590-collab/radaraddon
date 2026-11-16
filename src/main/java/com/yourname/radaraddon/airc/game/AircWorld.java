package com.yourname.radaraddon.airc.game;

import com.yourname.radaraddon.airc.AircTopology;
import com.yourname.radaraddon.vs2.VsPhysics;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * AIRC-3: the air chambers of the ships of one world (a server level, or the client's level: each side reads its own copy of
 * the ships' blocks and comes to the same pools, so nothing is sent). Driven by that world's tick: finds the ships, reads a
 * hull into a bitmap a little each tick, has it cut into pools on the background thread, and keeps for every ship a view the
 * queries can read from any thread. A hull is read again a moment after any of its blocks changes.
 */
public final class AircWorld {
	private static final Map<Level, AircWorld> WORLDS = new WeakHashMap<>();
	private static final AircShipView[] NONE = new AircShipView[0];
	/** Ticks between two looks for ships, two runs of the flooding rule, and from a block change to the hull's re-reading. */
	private static final int FIND_EVERY = 20, FLOOD_EVERY = 10, SETTLE_TICKS = 10, RETRY_TICKS = 40;

	private final Long2ObjectOpenHashMap<AircShipState> ships = new Long2ObjectOpenHashMap<>();
	private final Long2ObjectOpenHashMap<AircShipState> byChunk = new Long2ObjectOpenHashMap<>();
	private final AircWatertight rule = new AircWatertight();
	private volatile AircShipView[] views = NONE;
	private long tick;

	private AircWorld() {
	}

	public static AircWorld of(Level level) {
		synchronized (WORLDS) {
			return WORLDS.computeIfAbsent(level, l -> new AircWorld());
		}
	}

	/** The world's chambers if it has any yet (no new entry is made: for the queries). */
	public static AircWorld peek(Level level) {
		synchronized (WORLDS) {
			return WORLDS.get(level);
		}
	}

	public static void drop(Level level) {
		synchronized (WORLDS) {
			WORLDS.remove(level);
		}
	}

	public static void dropAll() {
		synchronized (WORLDS) {
			WORLDS.clear();
		}
	}

	public AircShipView[] views() {
		return views;
	}

	/** A block of this world changed (called from the chunk's own thread). */
	public void blockChanged(BlockPos pos) {
		AircShipState s;
		synchronized (byChunk) {
			s = byChunk.get(ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4));
		}
		if (s == null) return;
		s.dirty = true;
		s.changedDuringJob = true;
		s.dirtyTick = tick;
	}

	/** Lines for the debug command. */
	public List<String> report() {
		List<String> out = new ArrayList<>();
		for (AircShipState s : ships.values()) {
			AircTopology t = s.topology;
			int wet = 0;
			if (s.flooded != null) for (boolean f : s.flooded) if (f) wet++;
			out.add("ship " + s.shipId + ": " + (t == null ? "no pools yet" : t.pools() + " pools (" + wet + " reached by the sea), " + t.units.length + " boxes, " + t.interiorCells + " cells inside, cut in " + s.lastJobMillis + " ms")
					+ "; " + s.note);
		}
		if (out.isEmpty()) out.add("no ships");
		return out;
	}

	public void tick(Level level) {
		tick++;
		if (!AircConfig.enabled() || !VsPhysics.isLiveLevel(level)) {
			if (views.length != 0) views = NONE;
			return;
		}
		if (tick % FIND_EVERY == 1) find(level);
		long budget = AircConfig.scanBlocks();
		boolean changed = false;
		for (AircShipState s : ships.values()) {
			try {
				budget = work(level, s, budget);
				changed |= place(level, s);
			} catch (RuntimeException e) {
				s.note = "failed: " + e;
				s.scan = null;
				s.cutting = null;
				s.nextTryTick = tick + 20L * RETRY_TICKS;
			}
		}
		if (changed || tick % FIND_EVERY == 1) publish();
	}

	private void find(Level level) {
		List<Object> all = VsPhysics.allShips(level);
		int max = AircConfig.maxShips();
		for (Object ship : all) {
			long id = VsPhysics.shipId(ship);
			AircShipState s = ships.get(id);
			if (s == null) {
				if (ships.size() >= max) continue;
				s = new AircShipState(id);
				ships.put(id, s);
			}
			s.ship = ship;
			s.seenTick = tick;
			long[] chunks = VsPhysics.activeChunks(ship);
			Arrays.sort(chunks);
			if (!Arrays.equals(chunks, s.chunks)) {
				synchronized (byChunk) {
					for (long c : s.chunks) if (byChunk.get(c) == s) byChunk.remove(c);
					for (long c : chunks) byChunk.put(c, s);
				}
				s.chunks = chunks;
				s.dirty = true;
				s.dirtyTick = tick;
			}
		}
		for (Iterator<AircShipState> it = ships.values().iterator(); it.hasNext();) {
			AircShipState s = it.next();
			if (s.seenTick == tick) continue;
			synchronized (byChunk) {
				for (long c : s.chunks) if (byChunk.get(c) == s) byChunk.remove(c);
			}
			it.remove();
		}
	}

	/** The reading and cutting of one hull; returns what is left of the tick's budget. */
	private long work(Level level, AircShipState s, long budget) {
		if (s.cutting != null) {
			if (!s.cutting.isDone()) return budget;
			AircTopology t = null;
			try {
				t = s.cutting.join();
			} catch (RuntimeException e) {
				s.note = "cut failed: " + e.getCause();
				s.nextTryTick = tick + 20L * RETRY_TICKS;
			}
			s.cutting = null;
			s.lastJobMillis = (System.nanoTime() - s.jobStartNanos) / 1_000_000L;
			if (t != null && !s.changedDuringJob) {
				s.topology = t;
				s.flooded = null;
				s.view = null;
				s.builtTick = tick;
				s.note = "ok";
			}
			return budget;
		}
		if (s.scan == null) {
			if (!s.dirty || tick < s.nextTryTick || tick - s.dirtyTick < SETTLE_TICKS || s.chunks.length == 0) return budget;
			s.scan = new AircScan(level, s.chunks, AircConfig.maxCells());
			s.dirty = false;
			s.changedDuringJob = false;
			s.jobStartNanos = System.nanoTime();
		}
		if (budget <= 0) return budget;
		if (s.changedDuringJob) {
			// the hull changed under the scan: begin again when it has settled
			s.scan = null;
			s.dirty = true;
			return budget;
		}
		int state = s.scan.step(level, rule, budget);
		budget -= Math.min(budget, AircConfig.scanBlocks());
		switch (state) {
			case AircScan.DONE -> {
				s.cutting = AircJobs.cut(s.scan.grid());
				s.scan = null;
				s.note = "cutting";
			}
			case AircScan.FAILED -> {
				s.scan = null;
				s.dirty = true;
				s.nextTryTick = tick + RETRY_TICKS;
				s.note = "chunks not loaded";
			}
			case AircScan.EMPTY, AircScan.TOO_BIG -> {
				s.scan = null;
				s.topology = null;
				s.view = null;
				s.note = state == AircScan.EMPTY ? "no watertight blocks" : "hull over the cell limit";
			}
			default -> s.note = "reading";
		}
		return budget;
	}

	/** Where the ship lies now and which pools the sea reaches; true when the ship's view changed. */
	private boolean place(Level level, AircShipState s) {
		AircTopology t = s.topology;
		if (t == null || s.ship == null) {
			if (s.view == null) return false;
			s.view = null;
			return true;
		}
		// the ship's map both ways, from a point of its own hull (shipyard coordinates are far from the world's)
		Vec3 base = new Vec3(t.ox, t.oy, t.oz);
		Vec3 o = VsPhysics.pointToWorld(s.ship, base, false);
		Vec3 px = VsPhysics.pointToWorld(s.ship, base.add(1, 0, 0), false), py = VsPhysics.pointToWorld(s.ship, base.add(0, 1, 0), false), pz = VsPhysics.pointToWorld(s.ship, base.add(0, 0, 1), false);
		if (o == null || px == null || py == null || pz == null) return false;
		double[] toWorld = affine(base, o, px.subtract(o), py.subtract(o), pz.subtract(o));
		Vec3 lo = VsPhysics.pointToLocal(s.ship, o, false);
		Vec3 lx = VsPhysics.pointToLocal(s.ship, o.add(1, 0, 0), false), ly = VsPhysics.pointToLocal(s.ship, o.add(0, 1, 0), false), lz = VsPhysics.pointToLocal(s.ship, o.add(0, 0, 1), false);
		if (lo == null || lx == null || ly == null || lz == null) return false;
		double[] toShip = affine(o, lo, lx.subtract(lo), ly.subtract(lo), lz.subtract(lo));
		if (s.flooded == null || (tick + s.shipId) % FLOOD_EVERY == 0) s.flooded = AircFlood.reached(level, t, toWorld);
		s.view = new AircShipView(s.shipId, t, s.flooded, toShip, toWorld);
		return true;
	}

	/** The map p -> image + columns . (p - from), as twelve numbers (three rows of x y z and the constant). */
	private static double[] affine(Vec3 from, Vec3 image, Vec3 cx, Vec3 cy, Vec3 cz) {
		double[] m = new double[12];
		m[0] = cx.x;
		m[1] = cy.x;
		m[2] = cz.x;
		m[3] = image.x - (cx.x * from.x + cy.x * from.y + cz.x * from.z);
		m[4] = cx.y;
		m[5] = cy.y;
		m[6] = cz.y;
		m[7] = image.y - (cx.y * from.x + cy.y * from.y + cz.y * from.z);
		m[8] = cx.z;
		m[9] = cy.z;
		m[10] = cz.z;
		m[11] = image.z - (cx.z * from.x + cy.z * from.y + cz.z * from.z);
		return m;
	}

	private void publish() {
		int n = 0;
		for (AircShipState s : ships.values()) if (s.view != null) n++;
		AircShipView[] out = n == 0 ? NONE : new AircShipView[n];
		int i = 0;
		for (AircShipState s : ships.values()) if (s.view != null) out[i++] = s.view;
		views = out;
	}
}
