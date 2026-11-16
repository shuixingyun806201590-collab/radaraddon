package com.yourname.radaraddon.airc.game;

import com.yourname.radaraddon.airc.AircBox;
import com.yourname.radaraddon.airc.AircFlow;
import com.yourname.radaraddon.airc.AircFlowReport;
import com.yourname.radaraddon.airc.AircHydro;
import com.yourname.radaraddon.airc.AircParams;
import com.yourname.radaraddon.airc.AircPortal;
import com.yourname.radaraddon.airc.AircPose;
import com.yourname.radaraddon.airc.AircState;
import com.yourname.radaraddon.airc.AircTopology;
import com.yourname.radaraddon.vs2.VsPhysics;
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
	private static final double DT = 0.05, GRAVITY = 10.0, DENSITY = 1000.0, SEND_RANGE = 192.0, NO_SEA = -1.0e7;

	private final boolean server;
	private final Long2ObjectOpenHashMap<AircShipState> ships = new Long2ObjectOpenHashMap<>();
	private final Long2ObjectOpenHashMap<AircShipState> byChunk = new Long2ObjectOpenHashMap<>();
	private final AircWatertight rule = new AircWatertight();
	private final double[] box = new double[6], scratch = new double[8];
	private volatile AircShipView[] views = NONE;
	private AircParams params;
	private long tick;

	private AircWorld(boolean server) {
		this.server = server;
	}

	public static AircWorld of(Level level) {
		synchronized (WORLDS) {
			return WORLDS.computeIfAbsent(level, l -> new AircWorld(l instanceof ServerLevel));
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
		return out;
	}

	public void tick(Level level) {
		tick++;
		if (!AircConfig.enabled() || !VsPhysics.isLiveLevel(level)) {
			if (views.length != 0) fail();
			return;
		}
		if (tick % FIND_EVERY == 1) find(level);
		long budget = AircConfig.scanBlocks();
		for (AircShipState s : ships.values()) {
			try {
				budget = work(level, s, budget);
				place(level, s);
			} catch (RuntimeException e) {
				s.note = "failed: " + e;
				s.scan = null;
				s.cutting = null;
				s.view = null;
				s.dirty = true;
				s.nextTryTick = tick + 20L * RETRY_TICKS;
			}
		}
		publish();
	}

	/** Writes down the water of every ship that has changed since it was last written (the server is about to save or stop). */
	public void flush(ServerLevel level) {
		for (AircShipState s : ships.values()) if (s.unsaved) save(level, s);
	}

	private void find(Level level) {
		List<Object> all = VsPhysics.allShips(level);
		int max = AircConfig.maxShips();
		for (Object ship : all) {
			// the list is of every ship the world knows, in any dimension and loaded or not: only those that are here
			if (VsPhysics.knownElsewhere(level, ship)) continue;
			long id = VsPhysics.shipId(ship);
			if (id <= 0 || (server && VsPhysics.loadedShipById(level, id) == null)) continue;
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
			// the ship has gone (unloaded): what it holds is written down for when it comes back
			if (server && s.unsaved && level instanceof ServerLevel sl) save(sl, s);
			it.remove();
		}
	}

	/** The reading and cutting of one hull; returns what is left of the tick's budget. */
	private long work(Level level, AircShipState s, long budget) {
		if (s.cutting != null) {
			if (!s.cutting.isDone()) return budget;
			AircCut cut = null;
			try {
				cut = s.cutting.join();
			} catch (RuntimeException e) {
				s.note = "cut failed: " + e.getCause();
				s.dirty = true;
				s.nextTryTick = tick + 20L * RETRY_TICKS;
			}
			s.cutting = null;
			s.lastJobMillis = (System.nanoTime() - s.jobStartNanos) / 1_000_000L;
			// a hull that changed while it was cut is read again; but one that keeps changing still gets pools now and then
			if (cut != null && cut.topology != null && (!s.changedDuringJob || s.restarts >= 3)) adopt(level, s, cut);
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
				s.scan = null;
				s.topology = null;
				s.water = null;
				s.view = null;
				s.note = state == AircScan.EMPTY ? "no watertight blocks" : "hull over the cell limit";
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
		else if (server && level instanceof ServerLevel sl) restore(sl, s, t, now);
		s.topology = t;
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
		s.unsent = true;
		s.unsaved = server && before != null;
		s.note = "ok";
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
		s.view = new AircShipView(s.shipId, t, surface, held, inverse, m, s.seaY);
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
		if (!rep.asleep) flows(s, t, rep);

		double factor = AircConfig.waterWeight();
		// (a ship someone holds still is not pushed: putting a torque on it would wake it)
		if (factor > 0 && !VsPhysics.isStaticHeld(s.shipId) && s.water.totalWater(t) > 1.0e-3) {
			// the water lies to the low side as the ship lies now: its weight at its own centroid, about the ship's centre of mass
			AircHydro.floodWeight(t, s.water.water, pose, s.weightLevel, s.force);
			double v = s.force.waterVol;
			Vec3 centre = VsPhysics.massCentre(s.ship);
			if (v > 0 && centre != null) {
				double lx = s.force.waterMx / v + t.ox, ly = s.force.waterMy / v + t.oy, lz = s.force.waterMz / v + t.oz;
				double wx = m[0] * lx + m[1] * ly + m[2] * lz + m[3], wz = m[8] * lx + m[9] * ly + m[10] * lz + m[11];
				double weight = DENSITY * GRAVITY * v * factor;
				VsPhysics.applyForce(s.ship, new Vec3(0, -weight, 0));
				// r x F with F straight down
				VsPhysics.applyTorque(s.ship, new Vec3((wz - centre.z) * weight, 0, -(wx - centre.x) * weight));
			}
		}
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
		if (p == null || p.signature != s.signature) return;
		AircInbox.take(s.shipId, p);
		if (s.water == null) s.water = AircState.dry(t);
		Arrays.fill(s.water.water, 0);
		for (int i = 0; i < p.pool.length; i++) {
			int q = p.pool[i];
			if (q >= 0 && q < s.water.water.length && p.water[i] >= 0) s.water.water[q] = Math.min(p.water[i], t.poolVolume[q]);
		}
		s.flowPortal = p.portal;
		s.flowWater = p.flow;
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
		int n = 0;
		for (int q = 0; q < t.pools(); q++) if (s.water.water[q] > 1.0e-4) n++;
		int[] cells = new int[3 * n];
		float[] water = new float[n];
		for (int q = 0, k = 0; q < t.pools(); q++) {
			if (!(s.water.water[q] > 1.0e-4)) continue;
			AircBox b = t.units[t.poolUnits[q][0]];
			cells[3 * k] = b.x0 + t.ox;
			cells[3 * k + 1] = b.y0 + t.oy;
			cells[3 * k + 2] = b.z0 + t.oz;
			water[k++] = (float) s.water.volume(t, q);
		}
		AircSaved.of(level).put(s.shipId, n == 0 ? null : new AircSavedShip(cells, water));
	}

	/** The water the ship held when it was last written down, into the pools its cells are in now. */
	private static void restore(ServerLevel level, AircShipState s, AircTopology t, AircState now) {
		AircSavedShip saved = AircSaved.of(level).get(s.shipId);
		if (saved == null) return;
		for (int k = 0; k < saved.water.length; k++) {
			int u = t.unitAt(saved.cells[3 * k] - t.ox, saved.cells[3 * k + 1] - t.oy, saved.cells[3 * k + 2] - t.oz);
			if (u < 0 || !(saved.water[k] > 0)) continue;
			int q = t.unitPool[u];
			now.set(t, q, now.water[q] + saved.water[k]);
		}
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
