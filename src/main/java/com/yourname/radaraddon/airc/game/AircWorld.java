package com.yourname.radaraddon.airc.game;

import com.yourname.radaraddon.airc.AircBox;
import com.yourname.radaraddon.airc.AircFlow;
import com.yourname.radaraddon.airc.AircFlowReport;
import com.yourname.radaraddon.airc.AircHydro;
import com.yourname.radaraddon.airc.AircParams;
import com.yourname.radaraddon.airc.AircPortal;
import com.yourname.radaraddon.airc.AircPose;
import com.yourname.radaraddon.airc.AircState;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.airc.AircTopology;
import com.yourname.radaraddon.vs2.VsPhysics;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * AIRC-3: the air chambers of the ships of one world. Each side reads its own copy of the ships' blocks and cuts the hulls
 * into the same pools (a hull is read into a bitmap a little each tick and cut on the background thread; it is read again a
 * moment after a block of it that holds water out, or stops doing so, changes). The server then floods them: every tick the
 * flow network of each ship is stepped in the ship's pose against the sea about it, the weight of the water inside is put on
 * the ship, and the water in the pools is sent to the players near. The client only follows what it is sent. Both keep for
 * every ship a view the queries can read from any thread.
 */
public final class AircWorld {
	private static final Map<Level, AircWorld> WORLDS = new WeakHashMap<>();
	private static final AircShipView[] NONE = new AircShipView[0];
	/**
	 * Ticks: between two looks for ships; between two looks at the sea; from a block change to the hull's re-reading, and the
	 * longest a stream of changes may put it off; before a failed reading is tried again; between two messages of a ship whose
	 * water is changing, and of one whose water is not; between two writings-down of a ship's water; and how long a client
	 * goes on believing the last message.
	 */
	private static final int FIND_EVERY = 20, SEA_EVERY = 10, SETTLE_TICKS = 10, SETTLE_MOST = 100, RETRY_TICKS = 40, SEND_EVERY = 2, SEND_IDLE = 20, SAVE_EVERY = 100, HEARD_FOR = 100;
	/** Ticks: a ship whose tick failed is left alone this long; between two weedings of the saved water; a client that hears of another cut reads its hull again at most this often. */
	private static final int BROKEN_FOR = 800, WEED_EVERY = 1200, REREAD_EVERY = 200;
	private static final int LIFT_EVERY = 100;
	private static final double FLOAT_SHARE = 0.5;
	private static final double DT = 0.05, GRAVITY = 10.0, DENSITY = 1000.0, SEND_RANGE = 192.0, NO_SEA = -1.0e7;
	/** The worlds last asked for, one of each side: the entity hooks ask thousands of times a tick, nearly always for the same one. */
	private static volatile AircWorld lastServer, lastClient;

	private final boolean server;
	private final java.lang.ref.WeakReference<Level> level;
	/** Ships whose hulls went back to the AI pool: what was kept under their ids goes (any thread adds, the world's own takes). */
	private final java.util.concurrent.ConcurrentLinkedQueue<Long> pooled = new java.util.concurrent.ConcurrentLinkedQueue<>();
	private final LongOpenHashSet missing = new LongOpenHashSet();
	private final Long2ObjectOpenHashMap<AircShipState> ships = new Long2ObjectOpenHashMap<>();
	private final Long2ObjectOpenHashMap<AircShipState> byChunk = new Long2ObjectOpenHashMap<>();
	private final AircWatertight rule = new AircWatertight();
	private final double[] box = new double[6], scratch = new double[8];
	private volatile AircShipView[] views = NONE;
	private AircParams params;
	private long tick;

	private AircWorld(Level level) {
		this.server = level instanceof ServerLevel;
		this.level = new java.lang.ref.WeakReference<>(level);
	}

	public static AircWorld of(Level level) {
		synchronized (WORLDS) {
			return WORLDS.computeIfAbsent(level, AircWorld::new);
		}
	}

	/** The world's chambers if it has any yet (no new entry is made: for the queries). */
	public static AircWorld peek(Level level) {
		if (level == null) return null;
		AircWorld w = level.isClientSide ? lastClient : lastServer;
		if (w != null && w.level.get() == level) return w;
		synchronized (WORLDS) {
			w = WORLDS.get(level);
		}
		if (w != null) {
			if (level.isClientSide) lastClient = w;
			else lastServer = w;
		}
		return w;
	}

	public static void drop(Level level) {
		synchronized (WORLDS) {
			WORLDS.remove(level);
		}
		lastServer = lastClient = null;
	}

	public static void dropAll() {
		synchronized (WORLDS) {
			WORLDS.clear();
		}
		lastServer = lastClient = null;
	}

	/**
	 * The hull of this ship went back to the AI pool: its id will be another ship's. The water kept under it, in memory and
	 * written down, goes (from any thread; each world acts on it in its own next tick).
	 */
	public static void shipPooled(long shipId) {
		if (shipId <= 0) return;
		synchronized (WORLDS) {
			for (AircWorld w : WORLDS.values()) if (w.server) w.pooled.add(shipId);
		}
	}

	/** Every ship of this world is emptied of its water (the command). */
	public int drain() {
		int n = 0;
		for (AircShipState s : ships.values()) {
			if (s.topology == null || s.water == null || !(s.water.totalWater(s.topology) > 0)) continue;
			s.water = AircState.dry(s.topology);
			s.flow = server ? new AircFlow() : null;
			s.unsent = s.unsaved = true;
			n++;
		}
		return n;
	}

	public AircShipView[] views() {
		return views;
	}

	/** Nothing of this world's chambers is to be believed any more (its tick failed): the queries get no ship. */
	public void fail() {
		views = NONE;
		for (AircShipState s : ships.values()) s.view = null;
	}

	/**
	 * A block of this world changed (called from the world's own thread). Only a change between holding water out and not
	 * doing so matters: a furnace lighting, a crop growing or a repeater ticking leaves the hull as it was.
	 */
	public void blockChanged(BlockPos pos, BlockState before, BlockState after) {
		if (before == after) return;
		AircShipState s;
		synchronized (byChunk) {
			s = byChunk.get(ChunkPos.asLong(pos.getX() >> 4, pos.getZ() >> 4));
		}
		if (s == null || rule.solid(before) == rule.solid(after)) return;
		if (!s.dirty) s.firstDirtyTick = tick;
		s.dirty = true;
		s.changedDuringJob = true;
		s.dirtyTick = tick;
	}

	/**
	 * For the debug command: what the chambers make of a world point. Which ship, which cell of its grid, whether that cell is
	 * hull, outside or a pool; and of the pool: its size, its water, where its surface stands, how many openings it has.
	 */
	public String describe(double x, double y, double z) {
		for (AircShipState s : ships.values()) {
			AircShipView v = s.view;
			AircTopology t = s.topology;
			if (v == null || t == null || x < v.minX || x > v.maxX || y < v.minY || y > v.maxY || z < v.minZ || z > v.maxZ) continue;
			double[] l = new double[3];
			v.toShip(x, y, z, l);
			int gx = (int) Math.floor(l[0]) - t.ox, gy = (int) Math.floor(l[1]) - t.oy, gz = (int) Math.floor(l[2]) - t.oz;
			int u = t.unitAt(gx, gy, gz);
			String cell = String.format(java.util.Locale.ROOT, "ship %d, shipyard block %d %d %d: ", s.shipId, gx + t.ox, gy + t.oy, gz + t.oz);
			if (u == AircTopology.CELL_SOLID) {
				int q = v.poolAt(x, y, z);
				return cell + "hull (a block that holds water out)" + (q < 0 ? "; no pool beside it" : "; counted to pool " + q);
			}
			if (u < 0) return cell + "outside the hull";
			int q = t.unitPool[u], openings = 0, outside = 0;
			for (AircPortal p : t.portals) {
				if (t.internal(p)) continue;
				int a = t.poolA(p), b = t.poolB(p);
				if (a != q && b != q) continue;
				openings++;
				if (a < 0 || b < 0) outside++;
			}
			return cell + String.format(java.util.Locale.ROOT, "pool %d of %d, %.0f m3, %.3f m3 of water, surface at y %s (you asked at y %.2f), %d openings (%d to the outside)%s", q, t.pools(), t.poolVolume[q],
					s.water == null ? Double.NaN : s.water.volume(t, q), Double.isInfinite(v.surfaceY[q]) ? (v.surfaceY[q] > 0 ? "full" : "none") : String.format(java.util.Locale.ROOT, "%.2f", v.surfaceY[q]), y, openings, outside,
					q < s.pocket.length && s.pocket[q] ? ", a shut-in pocket" : "");
		}
		return "no ship's chambers here";
	}

	/**
	 * The bilge pump at a block of a ship (shipyard coordinates): takes up to `most` m3 out of the pools that touch the block's
	 * six faces, the first that has water first. The water leaves the ship. Returns how much was taken.
	 */
	public double pump(BlockPos pos, double most) {
		for (AircShipState s : ships.values()) {
			AircTopology t = s.topology;
			if (t == null || s.water == null) continue;
			int gx = pos.getX() - t.ox, gy = pos.getY() - t.oy, gz = pos.getZ() - t.oz;
			if (gx < 0 || gy < 0 || gz < 0 || gx >= t.nx || gy >= t.ny || gz >= t.nz) continue;
			double took = 0;
			for (int side = 0; side < 6 && took < most; side++) {
				int u = t.unitAt(gx + (side == 0 ? -1 : side == 1 ? 1 : 0), gy + (side == 2 ? -1 : side == 3 ? 1 : 0), gz + (side == 4 ? -1 : side == 5 ? 1 : 0));
				if (u < 0) continue;
				int q = t.unitPool[u];
				double w = s.water.water[q], part = Math.min(w, most - took);
				if (!(part > 0)) continue;
				s.water.set(t, q, w - part);
				took += part;
			}
			if (took > 0) s.unsent = s.unsaved = true;
			return took;
		}
		return 0;
	}

	/** Lines for the debug command. */
	public List<String> report() {
		List<String> out = new ArrayList<>();
		for (AircShipState s : ships.values()) {
			AircTopology t = s.topology;
			StringBuilder b = new StringBuilder("ship " + s.shipId + ": ");
			if (t == null) b.append("no pools yet");
			else {
				b.append(t.pools()).append(" pools, ").append(t.units.length).append(" boxes, ").append(t.interiorCells).append(" cells inside, cut in ").append(s.lastJobMillis).append(" ms");
				if (s.water != null) {
					int wet = 0;
					for (int q = 0; q < t.pools(); q++) if (s.water.water[q] > 1.0e-4) wet++;
					b.append(String.format(java.util.Locale.ROOT, "; %.1f m3 of water in %d pools, %d openings flowing", s.water.totalWater(t), wet, s.flowPortal.length));
					if (server) {
						b.append(String.format(java.util.Locale.ROOT, "; a step %.0f us (most %.0f), %d not converged; sea at ", s.stepMicros, s.stepMicrosMax, s.unconverged));
						b.append(Double.isNaN(s.seaY) ? "none" : String.format(java.util.Locale.ROOT, "%.2f", s.seaY));
					}
				}
			}
			out.add(b.append("; ").append(s.note).toString());
		}
		if (out.isEmpty()) out.add("no ships");
		out.add(AircDry.hooksSeen());
		return out;
	}

	public void tick(Level level) {
		tick++;
		if (!AircConfig.enabled() || !VsPhysics.isLiveLevel(level)) {
			if (views.length != 0) fail();
			return;
		}
		for (Long id; (id = pooled.poll()) != null;) {
			AircShipState s = ships.get(id.longValue());
			if (s != null) empty(s, "hull went back to the pool");
			if (level instanceof ServerLevel sl) AircSaved.of(sl).put(id, null);
		}
		if (tick % FIND_EVERY == 1) find(level);
		long budget = AircConfig.scanBlocks();
		for (AircShipState s : ships.values()) {
			if (tick < s.brokenUntilTick) continue;
			try {
				budget = work(level, s, budget);
				place(level, s);
			} catch (RuntimeException e) {
				// said aloud (with where it came from) the first times, then left alone a while: the hull is read afresh after that
				if (s.failures++ < 3) RadarAddonMod.LOGGER.error("[AIRC] ship {} failed ({}); its chambers rest for {} s", s.shipId, s.note, BROKEN_FOR / 20, e);
				s.note = "failed: " + e;
				s.scan = null;
				s.cutting = null;
				s.view = null;
				s.flow = server ? new AircFlow() : null;
				s.dirty = true;
				s.dirtyTick = s.firstDirtyTick = tick;
				s.brokenUntilTick = tick + BROKEN_FOR;
			}
		}
		publish();
	}

	/** The ship has no chambers and no water any more, until its hull has been read again. */
	private void empty(AircShipState s, String why) {
		s.scan = null;
		s.cutting = null;
		s.topology = null;
		s.water = null;
		s.flow = null;
		s.view = null;
		s.unsaved = false;
		s.dirty = true;
		s.dirtyTick = s.firstDirtyTick = tick;
		s.note = why;
		unload(s);
	}

	/** No water weighs on the ship any more. */
	private void unlift(AircShipState s) {
		if (!s.lifted) return;
		s.lifted = false;
		if (server && s.ship != null) VsPhysics.airLift(s.ship, 0, 0, 0, 0, 0, 0, 0);
	}

	/**
	 * Tonnes of lift for every cubic metre of dry room under the sea. The config's figure when it gives one. Else by the ship:
	 * so much that the whole ship is borne with half its chambers' room under water (ships here are built of blocks of real
	 * density, a hull of iron one block thick would not float on the plain tonne a cubic metre of water gives), a tonne at
	 * the least and the config's most at the most (a broom cupboard does not float a battleship).
	 */
	private static double liftDensity(AircShipState s, AircTopology t) {
		double fixed = AircConfig.chamberLift();
		if (fixed > 0) return fixed;
		double room = 0;
		for (double v : t.poolVolume) room += v;
		double mass = VsPhysics.mass(s.ship);
		if (!(room > 0) || !(mass > 0) || !Double.isFinite(mass)) return 1.0;
		return Math.min(Math.max(mass / 1000.0 / (FLOAT_SHARE * room), 1.0), Math.max(AircConfig.chamberLiftMost(), 1.0));
	}

	private void unload(AircShipState s) {
		unlift(s);
		if (!s.loaded) return;
		s.loaded = false;
		if (server && s.ship != null) VsPhysics.floodLoad(s.ship, 0, 0, 0, 0);
	}

	/** Writes down the water of every ship that has changed since it was last written (the server is about to save or stop). */
	public void flush(ServerLevel level) {
		for (AircShipState s : ships.values()) if (s.unsaved) save(level, s);
	}

	private void find(Level level) {
		List<Object> all = VsPhysics.allShips(level);
		int max = AircConfig.maxShips();
		// User 11-22: on a busy server (AI ships, TAOV hulls, wrecks) the slots went first come, so the ship a player is on
		// had air chambers some times and not others. When the ships outnumber the slots, those nearest a player go first.
		List<Object> order = all.size() > max ? byPlayerDistance(level, all) : all;
		int admitted = 0;
		for (Object ship : order) {
			// the list is of every ship the world knows, in any dimension and loaded or not: only those that are here
			if (VsPhysics.knownElsewhere(level, ship)) continue;
			long id = VsPhysics.shipId(ship);
			if (id <= 0 || (server && VsPhysics.loadedShipById(level, id) == null)) continue;
			// past the quota a ship is not seen this tick: one it held is let go below (its water written down) for a nearer one
			if (admitted >= max) continue;
			admitted++;
			AircShipState s = ships.get(id);
			if (s == null) {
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
				if (!s.dirty) s.firstDirtyTick = tick;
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
			// the ship has gone (unloaded, or to another dimension): what it holds is written down for when it is met again
			if (server && s.unsaved && level instanceof ServerLevel sl) save(sl, s);
			it.remove();
		}
		if (server && tick % WEED_EVERY == 1 && !all.isEmpty() && level instanceof ServerLevel sl) weed(sl, all);
	}

	/** The ships, nearest to any player of this world first (squared horizontal distance of the ship's position). */
	private static List<Object> byPlayerDistance(Level level, List<Object> all) {
		List<? extends net.minecraft.world.entity.player.Player> players = level.players();
		if (players.isEmpty()) return all;
		List<Object> sorted = new java.util.ArrayList<>(all);
		java.util.Map<Object, Double> d = new java.util.IdentityHashMap<>();
		for (Object ship : sorted) {
			net.minecraft.world.phys.Vec3 p = VsPhysics.worldPos(ship);
			double best = Double.MAX_VALUE;
			if (p != null) {
				for (net.minecraft.world.entity.player.Player pl : players) {
					double dx = pl.getX() - p.x, dz = pl.getZ() - p.z;
					best = Math.min(best, dx * dx + dz * dz);
				}
			}
			d.put(ship, best);
		}
		sorted.sort(java.util.Comparator.comparingDouble(d::get));
		return sorted;
	}

	/** Water written down for ships that are no more (twice running not among the ships the game knows) is struck out. */
	private void weed(ServerLevel level, List<Object> all) {
		AircSaved saved = AircSaved.of(level);
		long[] ids = saved.shipIds();
		if (ids.length == 0) {
			missing.clear();
			return;
		}
		LongOpenHashSet known = new LongOpenHashSet(all.size());
		for (Object ship : all) known.add(VsPhysics.shipId(ship));
		LongOpenHashSet now = new LongOpenHashSet();
		for (long id : ids) {
			if (known.contains(id)) continue;
			if (missing.contains(id)) saved.put(id, null);
			else now.add(id);
		}
		missing.clear();
		missing.addAll(now);
	}

	/** The reading and cutting of one hull; returns what is left of the tick's budget. */
	private long work(Level level, AircShipState s, long budget) {
		if (s.cutting != null) {
			if (!s.cutting.isDone()) return budget;
			AircCut cut = null;
			try {
				cut = s.cutting.join();
			} catch (RuntimeException e) {
				if (s.failures++ < 3) RadarAddonMod.LOGGER.error("[AIRC] cutting the hull of ship {} failed", s.shipId, e);
				s.note = "cut failed: " + e.getCause();
				s.dirty = true;
				s.nextTryTick = tick + 20L * RETRY_TICKS;
			}
			s.cutting = null;
			s.lastJobMillis = (System.nanoTime() - s.jobStartNanos) / 1_000_000L;
			// a hull that changed while it was cut is read again; but one that keeps changing (under fire) still gets pools: the
			// third reading running is taken as it is, and the next reading mends what it missed
			if (cut != null && cut.topology != null) {
				if (!s.changedDuringJob || s.restarts >= 3) adopt(level, s, cut);
				else s.restarts++;
			}
			return budget;
		}
		if (s.scan == null) {
			boolean settled = tick - s.dirtyTick >= SETTLE_TICKS || tick - s.firstDirtyTick >= SETTLE_MOST;
			if (!s.dirty || tick < s.nextTryTick || !settled || s.chunks.length == 0) return budget;
			s.scan = new AircScan(level, s.chunks, AircConfig.maxCells());
			s.dirty = false;
			s.changedDuringJob = false;
			s.jobStartNanos = System.nanoTime();
		}
		if (budget <= 0) return budget;
		if (s.changedDuringJob && s.restarts < 3) {
			// the hull changed under the scan: begin again when it has settled
			s.scan = null;
			s.restarts++;
			return budget;
		}
		int state = s.scan.step(level, rule, budget);
		budget -= Math.min(budget, AircConfig.scanBlocks());
		switch (state) {
			case AircScan.DONE -> {
				s.clearBlocks = s.scan.clear();
				s.partBlocks = s.scan.part();
				s.cutting = AircJobs.cut(s.scan.grid(), s.topology);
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
				empty(s, state == AircScan.EMPTY ? "no watertight blocks" : "hull over the cell limit");
				// (a hull with nothing in it is looked at again now and then: on a client its blocks may simply not have come yet;
				// one too big is not, until it changes)
				s.dirty = state == AircScan.EMPTY;
				s.nextTryTick = tick + REREAD_EVERY;
				if (level instanceof ServerLevel sl) AircSaved.of(sl).put(s.shipId, null);
			}
			default -> s.note = "reading";
		}
		return budget;
	}

	/** The hull has new pools: the water it held goes over into them. */
	private void adopt(Level level, AircShipState s, AircCut cut) {
		AircTopology t = cut.topology, was = s.topology;
		AircState before = s.water, now = AircState.dry(t);
		if (before != null && was != null && cut.before == was && cut.carry != null) cut.carry.apply(was, before, t, now);
		else if (server && level instanceof ServerLevel sl) {
			handOver(sl, s.shipId);
			restore(sl, s, t, now);
		}
		s.topology = t;
		s.faces = server ? new int[0] : faces(t, s.clearBlocks);
		s.pocket = new boolean[t.pools()];
		s.bottom = new int[t.pools()];
		Arrays.fill(s.bottom, Integer.MAX_VALUE);
		for (int u = 0; u < t.units.length; u++) s.bottom[t.unitPool[u]] = Math.min(s.bottom[t.unitPool[u]], t.units[u].y0);
		for (int q = 0; q < s.pocket.length; q++) s.pocket[q] = t.poolVolume[q] <= 4.5;
		for (AircPortal p : t.portals) {
			if (t.internal(p)) continue;
			int a = t.poolA(p), b = t.poolB(p);
			if (a >= 0) s.pocket[a] = false;
			if (b >= 0) s.pocket[b] = false;
		}
		s.clearBlocks = null;
		if (server || s.partBlocks == null) s.part = new int[0];
		else {
			s.part = s.partBlocks.clone();
			for (int i = 0; i + 2 < s.part.length; i += 3) {
				s.part[i] -= t.ox;
				s.part[i + 1] -= t.oy;
				s.part[i + 2] -= t.oz;
			}
		}
		s.partBlocks = null;
		s.signature = signature(t);
		// the client keeps what it had until the server speaks of the new pools (and has nothing until it has spoken once)
		s.water = server || before != null ? now : null;
		s.flow = server ? new AircFlow() : null;
		s.guess = new double[t.pools()];
		Arrays.fill(s.guess, Double.NaN);
		s.weightLevel = new double[t.pools()];
		s.flowPortal = new int[0];
		s.flowWater = new float[0];
		s.flowGas = new byte[0];
		s.view = null;
		s.restarts = 0;
		s.failures = 0;
		s.unsent = true;
		s.unsaved = server && before != null;
		s.note = "ok";
	}

	/**
	 * The faces water is seen through (see {@link AircShipView#faces}): every side of a see-through watertight block that
	 * looks on a room or on the outside, and every cell face of an opening to the outside.
	 */
	private static int[] faces(AircTopology t, int[] clear) {
		it.unimi.dsi.fastutil.ints.IntArrayList out = new it.unimi.dsi.fastutil.ints.IntArrayList();
		final int most = 6 * 2 * AircScan.MOST_CLEAR;
		if (clear != null) for (int i = 0; i + 2 < clear.length && out.size() < most; i += 3) {
			int x = clear[i] - t.ox, y = clear[i + 1] - t.oy, z = clear[i + 2] - t.oz;
			if (t.unitAt(x, y, z) != AircTopology.CELL_SOLID) continue;
			for (int side = 0; side < 6; side++) {
				int d = (side & 1) == 0 ? -1 : 1, u = t.unitAt(x + (side >> 1 == 0 ? d : 0), y + (side >> 1 == 1 ? d : 0), z + (side >> 1 == 2 ? d : 0));
				if (u == AircTopology.CELL_SOLID) continue;
				out.add(x);
				out.add(y);
				out.add(z);
				out.add(side);
				out.add(u >= 0 ? t.unitPool[u] : -1);
				out.add(-1);
			}
		}
		for (int index = 0; index < t.portals.length; index++) {
			AircPortal p = t.portals[index];
			if (!p.exterior() || out.size() >= most) continue;
			// the cell on the inside, and its side that looks out
			boolean insideIsB = p.a < 0;
			int along = insideIsB ? p.plane : p.plane - 1, side = 2 * p.axis + (insideIsB ? 0 : 1);
			for (int u = p.u0; u < p.u1; u++) for (int v = p.v0; v < p.v1 && out.size() < most; v++) {
				out.add(p.axis == 0 ? along : u);
				out.add(p.axis == 1 ? along : p.axis == 0 ? u : v);
				out.add(p.axis == 2 ? along : v);
				out.add(side);
				out.add(-1);
				out.add(index);
			}
		}
		return out.toIntArray();
	}

	/** A chunk has come (again) to this side: if a ship's blocks are in it, the ship's hull is read again. */
	public void chunkArrived(int chunkX, int chunkZ) {
		AircShipState s;
		synchronized (byChunk) {
			s = byChunk.get(ChunkPos.asLong(chunkX, chunkZ));
		}
		if (s == null) return;
		if (!s.dirty) s.firstDirtyTick = tick;
		s.dirty = true;
		s.changedDuringJob = true;
		s.dirtyTick = tick;
	}

	/** A number for a cut of a hull: two sides that cut the same blocks get the same. */
	private static int signature(AircTopology t) {
		int h = 17;
		for (int v : new int[]{t.nx, t.ny, t.nz, t.ox, t.oy, t.oz, t.pools(), t.units.length, t.portals.length}) h = h * 31 + v;
		for (int q = 0; q < t.pools(); q++) h = h * 31 + Double.hashCode(t.poolVolume[q]);
		for (AircPortal p : t.portals) h = h * 31 + p.hashCode();
		return h;
	}

	/** Where the ship lies now; on the server its flooding moves on a tick, on the client the server's word is taken. */
	private void place(Level level, AircShipState s) {
		AircTopology t = s.topology;
		if (t == null || s.ship == null) {
			s.view = null;
			return;
		}
		// the ship's map from a point of its own hull (shipyard coordinates are far from the world's), and its inverse
		Vec3 base = new Vec3(t.ox, t.oy, t.oz);
		Vec3 o = VsPhysics.pointToWorld(s.ship, base, false);
		Vec3 px = VsPhysics.pointToWorld(s.ship, base.add(1, 0, 0), false), py = VsPhysics.pointToWorld(s.ship, base.add(0, 1, 0), false), pz = VsPhysics.pointToWorld(s.ship, base.add(0, 0, 1), false);
		if (o == null || px == null || py == null || pz == null) {
			s.view = null;
			return;
		}
		double[] m = affine(base, o, px.subtract(o), py.subtract(o), pz.subtract(o));
		double[] inverse = inverse(m);
		double ux = m[4], uy = m[5], uz = m[6], scale = Math.sqrt(ux * ux + uy * uy + uz * uz);
		if (inverse == null || Math.abs(scale - 1) > 1.0e-3) {
			// a ship drawn to another scale: its cells are not metres; left to the world's own water
			s.view = null;
			s.note = "scaled ship: no chambers";
			return;
		}
		// the world height of the grid's origin: with it a pose gives world heights
		double height = ux * t.ox + uy * t.oy + uz * t.oz + m[7];
		if (tick - s.seaTick >= SEA_EVERY) {
			box(t, m, box);
			s.seaY = AircSea.surface(level, box[0], box[1], box[2], box[3], box[4], box[5]);
			s.seaTick = tick;
		}
		if (server) simulate(level, s, t, m, ux, uy, uz, height);
		else listen(s, t);
		if (s.water == null || (!server && tick - s.heardTick > HEARD_FOR)) {
			s.view = null;
			return;
		}
		AircPose pose = new AircPose(ux, uy, uz, height);
		int pools = t.pools();
		double[] surface = new double[pools], held = new double[pools];
		for (int q = 0; q < pools; q++) {
			double v = s.water.volume(t, q);
			held[q] = v;
			if (!(v > 1.0e-6)) surface[q] = Double.NEGATIVE_INFINITY;
			else if (v >= t.poolVolume[q] * (1 - 1.0e-9)) surface[q] = Double.POSITIVE_INFINITY;
			else {
				double eta = AircHydro.poolLevel(t, q, pose, v, s.guess[q], scratch);
				s.guess[q] = eta;
				surface[q] = eta + height;
			}
		}
		s.view = new AircShipView(s.shipId, t, surface, held, inverse, m, s.seaY, s.faces, s.part);
	}

	/** One tick of the ship's flooding, the weight of its water, and what is sent and written down. */
	private void simulate(Level level, AircShipState s, AircTopology t, double[] m, double ux, double uy, double uz, double height) {
		if (s.water == null || s.flow == null) return;
		double leak = AircConfig.airLeakSeconds();
		if (params == null || params.airLeakSeconds != leak) params = AircParams.of(GRAVITY, leak);
		AircPose pose = new AircPose(ux, uy, uz, height - (Double.isNaN(s.seaY) ? NO_SEA : s.seaY));
		AircFlowReport rep = s.report;
		long t0 = System.nanoTime();
		s.flow.step(t, s.water, pose, params, DT, rep);
		double micros = (System.nanoTime() - t0) / 1000.0;
		s.stepMicros += (micros - s.stepMicros) * 0.05;
		if (micros > s.stepMicrosMax) s.stepMicrosMax = micros;
		if (!rep.converged) s.unconverged++;
		if (rep.changed) s.unsent = s.unsaved = true;
		// Water lying on an open hatch in the lowest floor of its pool falls through it: at a metre a second over the hatch at
		// the least, whatever the law of the openings gives. By that law alone the last of it ran ever slower, and once the
		// network slept it stayed: a slab of water hung in the stairwell's opening with nothing under it, and the deck above
		// kept a skin that leaked for minutes (the user, in game). Only on a ship lying the right way up, only into a pool with
		// room left, and not against water the law sends up through the hatch.
		boolean fell = false;
		for (int i = 0; pose.uy > 0.7 && i < t.portals.length && i < rep.water.length; i++) {
			AircPortal p = t.portals[i];
			if (p.axis != 1 || p.b < 0 || rep.water[i] > 1.0e-3) continue;
			// (a hatch in the ship's own bottom: only while it is clear of the sea; that water leaves the ship)
			if (p.a < 0 && !(pose.height(0.5 * (p.u0 + p.u1), p.plane, 0.5 * (p.v0 + p.v1)) > 0.05)) continue;
			int below = p.a < 0 ? -1 : t.unitPool[p.a], above = t.unitPool[p.b];
			if (below == above || above >= s.bottom.length || s.bottom[above] != p.plane) continue;
			double w = s.water.water[above], room = below < 0 ? Double.MAX_VALUE : t.poolVolume[below] - s.water.water[below];
			if (!(w > 0) || !(room > 1.0e-6)) continue;
			double more = Math.min(Math.min(w, room), 1.0 * DT * p.area()) + Math.min(rep.water[i], 0) * DT;
			if (!(more > 1.0e-9)) continue;
			s.water.set(t, above, w - more);
			if (below >= 0) s.water.set(t, below, s.water.water[below] + more);
			rep.water[i] -= more / DT;
			fell = true;
		}
		if (fell) s.unsent = s.unsaved = true;
		if (!rep.asleep || fell) flows(s, t, rep);
		// The last film of water in a pool goes of itself. By the law of the openings it never would: the thinner the sheet
		// over a sill, the slower it runs (as its depth to the power 1.5), and what lies under the sill cannot run at all, so
		// every flooded deck kept a skin of water that leaked on for minutes (the user, in game: "a very thin layer that leaks
		// and leaks and is never gone"). Under two thousandths of the pool's volume (a quarter of a cubic metre at most) a
		// tenth of it is taken away each tick. This water is not accounted for anywhere: it is simply gone.
		for (int q = 0; q < t.pools(); q++) {
			double w = s.water.water[q];
			if (!(w > 0)) continue;
			// (a pocket of a few cells with no opening at all, shut in between blocks standing in a room: whatever water
			// it was given when the room was cut anew can never leave it, and showed as a square of water round a seat or a
			// radio set in a dry cabin, seen in the user's game. It holds none.)
			if (q < s.pocket.length && s.pocket[q]) {
				s.water.set(t, q, 0);
				s.unsent = s.unsaved = true;
				continue;
			}
			if (w >= Math.min(0.002 * t.poolVolume[q], 0.25)) continue;
			s.water.set(t, q, w < 1.0e-3 ? 0 : w * 0.9);
			s.unsent = s.unsaved = true;
		}

		double factor = AircConfig.waterWeight();
		// (whether the pools' water levels were reckoned this tick: the lift below then takes them instead of solving them again)
		boolean levels = false;
		if (factor > 0 && s.water.totalWater(t) > 1.0e-3) {
			// the water lies to the low side as the ship lies now; its weight and where its centroid is in the ship are told to the
			// ship's own inducer, which puts them on the ship every physics step (and leaves a static ship alone)
			if (s.weightEach.length != 4 * t.pools()) s.weightEach = new double[4 * t.pools()];
			AircHydro.floodWeight(t, s.water.water, pose, s.weightLevel, s.force, s.weightEach);
			levels = true;
			double v = s.force.waterVol;
			if (v > 0) s.loaded = VsPhysics.floodLoad(s.ship, DENSITY * GRAVITY * v * factor, s.force.waterMx / v + t.ox, s.force.waterMy / v + t.oy, s.force.waterMz / v + t.oz);
		} else unload(s);
		// The chambers' own buoyancy. VS floats a ship by its blocks alone: the air a hull shuts in counts for nothing, so a
		// holed cabin cost a ship only the weight of the water in it ("a tonne feels too little": the user), which whatever
		// keeps the ship up (floater blocks, a helm's factor) answers at once. Here every cubic metre of dry room under the
		// sea pushes up, at that room's own centroid; flooded, that push is gone, on top of the water's weight.
		if (AircConfig.chamberBuoyancy() && !Double.isNaN(s.seaY) && s.ship != null) {
			if (tick - s.liftTick >= LIFT_EVERY || !(s.liftDensity > 0)) {
				s.liftTick = tick;
				s.liftDensity = liftDensity(s, t);
			}
			// (reckoned anew only when the ship has turned, risen or sunk, or its water changed, by more than a little: see AircLift)
			s.lift.update(t, s.water.water, pose, levels ? s.weightLevel : null, levels ? s.weightEach : null, levels ? s.force.waterVol : s.water.totalWater(t));
			double each = s.liftDensity * DENSITY * GRAVITY, v = s.lift.vol;
			if (v > 1.0e-6) {
				double cx = s.lift.mx / v, cy = s.lift.my / v, cz = s.lift.mz / v;
				s.lifted = VsPhysics.airLift(s.ship, each * v, cx + t.ox, cy + t.oy, cz + t.oz, each * s.lift.area, s.lift.height + s.seaY, each * s.lift.room);
			} else unlift(s);
		} else unlift(s);
		if ((s.unsent && tick - s.sentTick >= SEND_EVERY) || tick - s.sentTick >= SEND_IDLE) send(level, s, t, m);
		if (s.unsaved && tick - s.savedTick >= SAVE_EVERY && level instanceof ServerLevel sl) save(sl, s);
	}

	/** The openings something passes through, from a step's report. */
	private static void flows(AircShipState s, AircTopology t, AircFlowReport rep) {
		int n = 0;
		for (int i = 0; i < rep.water.length; i++) if (Math.abs(rep.water[i]) > 1.0e-3 || rep.gasAB[i] > 1.0e-3 || rep.gasBA[i] > 1.0e-3) n++;
		if (n > AircWaterPacket.MAX_ENTRIES) n = AircWaterPacket.MAX_ENTRIES;
		if (s.flowPortal.length != n) {
			s.flowPortal = new int[n];
			s.flowWater = new float[n];
			s.flowGas = new byte[n];
			s.unsent = true;
		}
		for (int i = 0, k = 0; i < rep.water.length && k < n; i++) {
			if (!(Math.abs(rep.water[i]) > 1.0e-3 || rep.gasAB[i] > 1.0e-3 || rep.gasBA[i] > 1.0e-3)) continue;
			s.flowPortal[k] = i;
			s.flowWater[k] = (float) rep.water[i];
			s.flowGas[k++] = (byte) ((rep.gasAB[i] > 1.0e-3 ? 1 : 0) | (rep.gasBA[i] > 1.0e-3 ? 2 : 0));
		}
	}

	private void send(Level level, AircShipState s, AircTopology t, double[] m) {
		s.sentTick = tick;
		s.unsent = false;
		if (!(level instanceof ServerLevel sl)) return;
		box(t, m, box);
		double cx = 0.5 * (box[0] + box[3]), cy = 0.5 * (box[1] + box[4]), cz = 0.5 * (box[2] + box[5]);
		double reach = SEND_RANGE + 0.5 * Math.max(box[3] - box[0], box[5] - box[2]);
		AircWaterPacket packet = null;
		for (ServerPlayer player : sl.players()) {
			if (player.distanceToSqr(cx, cy, cz) > reach * reach) continue;
			if (packet == null) {
				int n = 0;
				for (int q = 0; q < t.pools(); q++) if (s.water.water[q] > 1.0e-5) n++;
				n = Math.min(n, AircWaterPacket.MAX_ENTRIES);
				int[] pool = new int[n];
				float[] water = new float[n];
				for (int q = 0, k = 0; q < t.pools() && k < n; q++) {
					if (!(s.water.water[q] > 1.0e-5)) continue;
					pool[k] = q;
					water[k++] = (float) s.water.volume(t, q);
				}
				packet = new AircWaterPacket(s.shipId, s.signature, pool, water, s.flowPortal, s.flowWater, s.flowGas);
			}
			AircNetwork.sendTo(player, packet);
		}
	}

	/** The client: the server's newest word of this ship, when it is of the same cut of the hull. */
	private void listen(AircShipState s, AircTopology t) {
		AircWaterPacket p = AircInbox.peek(s.shipId);
		if (p != null && p.signature != s.signature && !s.dirty && s.scan == null && s.cutting == null && tick - s.rereadTick >= REREAD_EVERY) {
			// the server speaks of another cut of this hull than the one made here: the hull is read again (now and then)
			s.rereadTick = tick;
			s.dirty = true;
			s.dirtyTick = s.firstDirtyTick = tick;
		}
		if (p == null || p.signature != s.signature) return;
		AircInbox.take(s.shipId, p);
		if (s.water == null) s.water = AircState.dry(t);
		Arrays.fill(s.water.water, 0);
		for (int i = 0; i < p.pool.length; i++) {
			int q = p.pool[i];
			if (q >= 0 && q < s.water.water.length && p.water[i] >= 0) s.water.water[q] = Math.min(p.water[i], t.poolVolume[q]);
		}
		// where the water went one way a moment ago and goes the other way now, it is taken to its new way slowly: between two
		// waters at nearly one height the flow turns about from one word to the next, and the stream drawn there would
		// jump from side to side; turning about for good takes a few words more
		float[] flow = p.flow.clone();
		for (int i = 0; i < flow.length && i < p.portal.length; i++) {
			for (int j = 0; j < s.flowPortal.length && j < s.flowWater.length; j++) {
				if (s.flowPortal[j] != p.portal[i]) continue;
				float was = s.flowWater[j];
				if (was * flow[i] < 0) flow[i] = was + 0.35f * (flow[i] - was);
				break;
			}
		}
		s.flowPortal = p.portal;
		s.flowWater = flow;
		s.flowGas = p.gas;
		s.heardTick = tick;
	}

	/** The flows the view's drawing needs: the openings something passes through (indices into the topology's portals). */
	public int[] flowPortals(long shipId) {
		AircShipState s = ships.get(shipId);
		return s == null ? new int[0] : s.flowPortal;
	}

	public float[] flowWater(long shipId) {
		AircShipState s = ships.get(shipId);
		return s == null ? new float[0] : s.flowWater;
	}

	public byte[] flowGas(long shipId) {
		AircShipState s = ships.get(shipId);
		return s == null ? new byte[0] : s.flowGas;
	}

	private void save(ServerLevel level, AircShipState s) {
		s.savedTick = tick;
		s.unsaved = false;
		AircTopology t = s.topology;
		if (t == null || s.water == null) return;
		// the pools that are not simply dry rooms of air at one atmosphere: with water, or with their gas squeezed or thinned
		int n = 0;
		for (int q = 0; q < t.pools(); q++) if (worthSaving(t, s.water, q)) n++;
		int[] cells = new int[3 * n];
		double[] water = new double[n], air = new double[n];
		for (int q = 0, k = 0; q < t.pools(); q++) {
			if (!worthSaving(t, s.water, q)) continue;
			AircBox b = t.units[t.poolUnits[q][0]];
			cells[3 * k] = b.x0 + t.ox;
			cells[3 * k + 1] = b.y0 + t.oy;
			cells[3 * k + 2] = b.z0 + t.oz;
			water[k] = s.water.volume(t, q);
			air[k++] = Math.max(s.water.air[q], 0);
		}
		AircSaved.of(level).put(s.shipId, n == 0 ? null : new AircSavedShip(cells, water, air));
	}

	private static boolean worthSaving(AircTopology t, AircState st, int q) {
		return st.water[q] > 1.0e-4 || Math.abs(st.air[q] - t.poolVolume[q]) > 1.0e-3 * t.poolVolume[q];
	}

	/**
	 * The ship is met in this world: if another world of this server still holds it (it changed dimension a moment ago), that
	 * one writes its water down now and lets go of it.
	 */
	private void handOver(ServerLevel here, long shipId) {
		List<Map.Entry<Level, AircWorld>> others;
		synchronized (WORLDS) {
			others = new ArrayList<>(WORLDS.entrySet());
		}
		for (Map.Entry<Level, AircWorld> e : others) {
			AircWorld w = e.getValue();
			if (w == this || !w.server || !(e.getKey() instanceof ServerLevel there)) continue;
			AircShipState s = w.ships.get(shipId);
			if (s == null || s.water == null) continue;
			w.save(there, s);
			w.empty(s, "gone to another dimension");
		}
	}

	/** What the ship held when it was last written down, into the pools its cells are in now. */
	private static void restore(ServerLevel level, AircShipState s, AircTopology t, AircState now) {
		AircSavedShip saved = AircSaved.of(level).get(s.shipId);
		if (saved == null) return;
		int pools = t.pools();
		double[] water = new double[pools], air = new double[pools];
		boolean[] met = new boolean[pools];
		for (int k = 0; k < saved.water.length; k++) {
			int u = t.unitAt(saved.cells[3 * k] - t.ox, saved.cells[3 * k + 1] - t.oy, saved.cells[3 * k + 2] - t.oz);
			if (u < 0 || !(saved.water[k] >= 0)) continue;
			int q = t.unitPool[u];
			met[q] = true;
			water[q] += saved.water[k];
			air[q] += saved.air != null && saved.air[k] >= 0 ? saved.air[k] : Double.NaN;
		}
		for (int q = 0; q < pools; q++) {
			if (!met[q]) continue;
			now.set(t, q, water[q]);
			// its gas as it was (squeezed in a pocket under the sea, say); when none was written down, one atmosphere
			if (!Double.isNaN(air[q])) now.air[q] = Math.min(air[q], 50 * t.poolVolume[q]);
		}
		now.touch();
	}

	/** The world box of the grid's eight corners, into out (min x y z, max x y z). */
	private static void box(AircTopology t, double[] m, double[] out) {
		out[0] = out[1] = out[2] = Double.POSITIVE_INFINITY;
		out[3] = out[4] = out[5] = Double.NEGATIVE_INFINITY;
		for (int c = 0; c < 8; c++) {
			double lx = t.ox + ((c & 1) == 0 ? 0 : t.nx), ly = t.oy + ((c & 2) == 0 ? 0 : t.ny), lz = t.oz + ((c & 4) == 0 ? 0 : t.nz);
			for (int r = 0; r < 3; r++) {
				double w = m[4 * r] * lx + m[4 * r + 1] * ly + m[4 * r + 2] * lz + m[4 * r + 3];
				if (w < out[r]) out[r] = w;
				if (w > out[3 + r]) out[3 + r] = w;
			}
		}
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

	/** The inverse of such a map, or null when it has none. */
	public static double[] inverse(double[] m) {
		double a = m[0], b = m[1], c = m[2], d = m[4], e = m[5], f = m[6], g = m[8], h = m[9], i = m[10];
		double det = a * (e * i - f * h) - b * (d * i - f * g) + c * (d * h - e * g);
		if (!(Math.abs(det) > 1.0e-9)) return null;
		double[] n = new double[12];
		n[0] = (e * i - f * h) / det;
		n[1] = (c * h - b * i) / det;
		n[2] = (b * f - c * e) / det;
		n[4] = (f * g - d * i) / det;
		n[5] = (a * i - c * g) / det;
		n[6] = (c * d - a * f) / det;
		n[8] = (d * h - e * g) / det;
		n[9] = (b * g - a * h) / det;
		n[10] = (a * e - b * d) / det;
		n[3] = -(n[0] * m[3] + n[1] * m[7] + n[2] * m[11]);
		n[7] = -(n[4] * m[3] + n[5] * m[7] + n[6] * m[11]);
		n[11] = -(n[8] * m[3] + n[9] * m[7] + n[10] * m[11]);
		return n;
	}

	private void publish() {
		int n = 0;
		for (AircShipState s : ships.values()) if (s.view != null) n++;
		if (n == 0) {
			if (views.length != 0) views = NONE;
			return;
		}
		AircShipView[] out = new AircShipView[n];
		int i = 0;
		for (AircShipState s : ships.values()) if (s.view != null) out[i++] = s.view;
		views = out;
	}
}
