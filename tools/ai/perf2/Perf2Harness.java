import com.yourname.radaraddon.ai.ship.ShipDepthBook;
import com.yourname.radaraddon.ai.ship.ShipDepthGen;
import com.yourname.radaraddon.ai.ship.ShipDepthTally;
import com.yourname.radaraddon.ai.ship.ShipHelmModel;
import com.yourname.radaraddon.ai.ship.nav.*;
import com.yourname.radaraddon.campaign.CampaignPeek;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;

/**
 * PERF2 offline bench (card docs/ai/tasks/2026-10-30-perf2-terrain-taov-spawn.md). Modes:
 *   terrain  : the SH-NAV chart's call pattern (four ships patrolling an archipelago, planning and sailing) plus six virtual aircraft,
 *              once over a faithful copy of the old ShipDepth + CampaignTerrain.genHeight memos and once over ShipDepthBook +
 *              CampaignHeightMemo (+ an emulated worker); prints per-tick generator calls, hit rates, clears, NaN answers.
 *   identity : both pipelines with no eviction / no clear: the stream of answers the chart sees must be identical (worker on, random latency).
 *   unit     : memo / book / pace unit checks (generations keep recent keys, LRU keeps the region in use, budget, self check, eviction).
 *   pace     : the campaign spawn scheduler, old loop vs the paced loop on one synthetic reinforcement timeline.
 * Prints one JSON object. Not shipped.
 */
public class Perf2Harness {
	static final double SEA = 63.0;

	/** Analytic world: deep sea (40 m) with islands; the "generator" answers are ints of it. Counts every generator call. */
	static final class World {
		final List<double[]> islands = new ArrayList<>();
		long calls;

		World island(double x, double z, double r) { islands.add(new double[] { x, z, r }); return this; }

		double depth(double x, double z) {
			double d = 40.0;
			for (double[] c : islands) {
				double e = Math.hypot(x - c[0], z - c[1]) - c[2];
				d = Math.min(d, e <= 0 ? -6.0 : 40.0 * Math.min(1.0, e / 30.0));
			}
			return d;
		}

		/** type 0 = OCEAN_FLOOR_WG (first free y above the floor), 1 = WORLD_SURFACE_WG. */
		int gen(int x, int z, int type) {
			calls++;
			int floor = (int) Math.floor(SEA - depth(x + 0.5, z + 0.5)) + 1;
			return type == 0 ? floor : Math.max(floor, (int) SEA + 1);
		}
	}

	/** CampaignTerrain's per-tick generator count (probeTick / probes / PROBES_PER_TICK = 2 for aircraft). */
	static final class AirCounter {
		long tick = -1;
		int probes;
		void charge(long now) { if (now != tick) { tick = now; probes = 0; } probes++; }
		boolean budget(long now) { return now != tick || probes < 2; }
	}

	interface Pipe {
		double floorY(int x, int z, long now);
		int genHeight(int x, int z, int type, long now);
		AirCounter air();
		String stats();
		long shipGenMain();
		long clears();
	}

	static long genKey(int x, int z, int type) {
		return (((long) (x >> 2)) << 32) ^ ((z >> 2) & 0xffffffffL) ^ ((long) type << 60);
	}

	/** Faithful copy of the old code: ShipDepth (HashMap<Long, Double>, clear at CACHE_MAX, 24 a tick) over genHeight (clear at 200 000). */
	static final class OldPipe implements Pipe {
		final World w;
		final AirCounter air = new AirCounter();
		final HashMap<Long, Double> gen = new HashMap<>();
		final HashMap<Long, Integer> genCache = new HashMap<>();
		final int cacheMax, genCacheMax;
		long tick = -1;
		int probes;
		long depthClears, genClears, shipGen, hits, genHits, genMiss;

		OldPipe(World w, int cacheMax, int genCacheMax) { this.w = w; this.cacheMax = cacheMax; this.genCacheMax = genCacheMax; }

		public AirCounter air() { return air; }

		public int genHeight(int x, int z, int type, long now) {
			long key = genKey(x, z, type);
			Integer hit = genCache.get(key);
			if (hit != null) { genHits++; return hit; }
			genMiss++;
			air.charge(now);
			int h = w.gen(x, z, type);
			if (genCache.size() > genCacheMax) { genCache.clear(); genClears++; }
			genCache.put(key, h);
			return h;
		}

		public double floorY(int x, int z, long now) {
			long key = (((long) Math.floorDiv(x, 8)) << 32) ^ (Math.floorDiv(z, 8) & 0xffffffffL);
			Double hit = gen.get(key);
			if (hit != null) { hits++; return hit; }
			if (now != tick) { tick = now; probes = 0; }
			if (probes >= 24) return Double.NaN;
			probes++;
			long before = w.calls;
			double h = genHeight(Math.floorDiv(x, 8) * 8 + 4, Math.floorDiv(z, 8) * 8 + 4, 0, now);
			shipGen += w.calls - before;
			if (gen.size() > cacheMax) { gen.clear(); depthClears++; }
			gen.put(key, h);
			return h;
		}

		public long shipGenMain() { return shipGen; }
		public long clears() { return depthClears + genClears; }

		public String stats() {
			return String.format(Locale.ROOT, "{\"depthHits\":%d,\"depthClears\":%d,\"genClears\":%d,\"genHits\":%d,\"genMiss\":%d,\"depthSize\":%d,\"genSize\":%d}",
				hits, depthClears, genClears, genHits, genMiss, gen.size(), genCache.size());
		}
	}

	/** The emulated ShipDepthWorker: a FIFO of at most 4096 probes, answered after `latency` ticks, at most `rate` a tick. */
	static final class FakeWorker {
		final World w;
		final ArrayDeque<long[]> queue = new ArrayDeque<>();
		final java.util.Random rnd;
		int latency, rate;
		boolean corrupt, on = true;
		long done;

		FakeWorker(World w, int latency, int rate, long seed) { this.w = w; this.latency = latency; this.rate = rate; rnd = new java.util.Random(seed); }

		boolean offer(int x, int z, long now) {
			if (!on || queue.size() >= 4096) return false;
			queue.add(new long[] { x, z, now + latency + (rnd.nextInt(3)) });
			return true;
		}

		/** What ShipDepth.drain hands the book at the first call of a tick. */
		void deliver(long now, ShipDepthBook book) {
			int n = 0;
			while (!queue.isEmpty() && queue.peek()[2] <= now && n < rate) {
				long[] j = queue.poll();
				int x = (int) j[0], z = (int) j[1];
				// the worker's own generator: same numbers, not counted as server-thread work
				int h = (int) Math.floor(SEA - w.depth(x + 0.5, z + 0.5)) + 1;
				book.ready(x, z, corrupt ? h + 1 : h);
				done++;
				n++;
			}
		}
	}

	static final class NewPipe implements Pipe, ShipDepthGen {
		final World w;
		final AirCounter air = new AirCounter();
		final ShipDepthBook book;
		final ShipDepthTally tally = new ShipDepthTally(24);
		final CampaignPeek.Memo memo;
		final FakeWorker worker;
		long now, drainedAt = Long.MIN_VALUE, shipGen, mism;

		NewPipe(World w, int regions, int memoLimit, FakeWorker worker) {
			this.w = w;
			book = new ShipDepthBook(regions);
			memo = new CampaignPeek.Memo(memoLimit);
			this.worker = worker;
			if (worker == null) book.dropWorker();
		}

		public AirCounter air() { return air; }

		public int genHeight(int x, int z, int type, long now) {
			long key = genKey(x, z, type);
			int hit = memo.get(key);
			if (hit != CampaignPeek.Memo.absent()) return hit;
			air.charge(now);
			int h = w.gen(x, z, type);
			memo.put(key, h);
			return h;
		}

		public double floorY(int x, int z, long now) {
			this.now = now;
			if (worker != null && now != drainedAt) { drainedAt = now; worker.deliver(now, book); }
			return book.floorY(x, z, now, tally, this);
		}

		public double probe(int x, int z) { shipGen++; return w.gen(x, z, 0); }
		public boolean offer(int x, int z) { return worker != null && worker.offer(x, z, now); }
		public void charge() { air.charge(now); }
		public void mismatch(int x, int z, double a, double b) { mism++; if (worker != null) worker.on = false; }
		public long shipGenMain() { return shipGen; }
		public long clears() { return memo.turnovers(); }

		public String stats() {
			return String.format(Locale.ROOT, "{\"hits\":%d,\"probes\":%d,\"sync\":%d,\"worker\":%d,\"deferred\":%d,\"offered\":%d,\"evicted\":%d,\"regions\":%d,\"mismatch\":%d,\"memoHits\":%d,\"memoMiss\":%d,\"memoTurnovers\":%d,\"workerDone\":%d,\"workerOff\":%b}",
				book.hits, book.probes, book.syncProbes, book.workerProbes, book.deferred, book.offered, book.evicted, book.regions(), mism,
				memo.hits(), memo.misses(), memo.turnovers(), worker == null ? 0 : worker.done, book.workerOff());
		}
	}

	/** SH-NAV ShipDepthSource over a pipe (ShipDepthChart: floor - 1). Records the answer stream. */
	static final class Chart implements ShipDepthSource {
		final Pipe p;
		final World w;
		long now, answers, nan, wrong, hash = 0xcbf29ce484222325L;

		Chart(Pipe p, World w) { this.p = p; this.w = w; }

		public double floorY(int x, int z) {
			double f = p.floorY(x, z, now);
			answers++;
			long bits = Double.doubleToLongBits(f);
			hash = (hash ^ bits) * 0x100000001b3L;
			if (Double.isNaN(f)) { nan++; return Double.NaN; }
			// a known answer must be exactly the generator's at the cell centre
			int cx = Math.floorDiv(x, 8) * 8 + 4, cz = Math.floorDiv(z, 8) * 8 + 4;
			long c = w.calls;
			int truth = w.gen(cx, cz, 0);
			w.calls = c;
			if (f != truth) wrong++;
			return f - 1;
		}
	}

	static final class Ship {
		final ShipHelmModel m = ShipHelmModel.xgetl();
		final ShipNavHull hull = ShipNavHull.xgetl(20.0);
		final ShipNavFollower fol = new ShipNavFollower(hull);
		final ShipNavState st = new ShipNavState();
		final double[][] legs;
		int leg, arrivals, replans;
		ShipNavSearch search;
		ShipRoute route;
		double minClear = Double.POSITIVE_INFINITY;
		final long id;

		Ship(long id, double[][] legs) { this.id = id; this.legs = legs; m.x = legs[0][0]; m.z = legs[0][1]; leg = 1; m.heading = Math.atan2(legs[1][0] - m.x, legs[1][1] - m.z); }
	}

	static World archipelago() {
		World w = new World();
		for (int i = 0; i < 40; i++) {
			double cx = 700 + (i % 8) * 1400 + ((i / 8) % 2) * 600, cz = 800 + (i / 8) * 2000;
			w.island(cx, cz, 160 + (i * 37) % 180);
		}
		return w;
	}

	static double[][][] patrols() {
		return new double[][][] {
			{ { 200, 200 }, { 11400, 4200 }, { 11400, 9600 }, { 300, 9600 } },
			{ { 11600, 300 }, { 300, 5200 }, { 6000, 9800 }, { 11500, 500 } },
			{ { 300, 9900 }, { 6000, 200 }, { 11600, 9900 }, { 6000, 5000 } },
			{ { 6000, 10000 }, { 200, 400 }, { 11800, 4800 }, { 400, 7000 } } };
	}

	/** Four ships patrol their legs for `ticks` (plan with the shared budget, follow, replan on arrival); six aircraft probe their floors. */
	static String runTerrain(Pipe p, World w, int ticks) {
		Chart chart = new Chart(p, w);
		ShipNavMap map = new ShipNavMap(chart, SEA, 8.0);
		ShipNavBudget budget = new ShipNavBudget(512, 4000);
		List<Ship> ships = new ArrayList<>();
		double[][][] legs = patrols();
		for (int i = 0; i < legs.length; i++) ships.add(new Ship(i + 1, legs[i]));
		int[] perTickShip = new int[ticks], perTickAir = new int[ticks];
		long airProbes = 0, airDeferred = 0, airAsks = 0;
		double[][] air = new double[6][];
		for (int i = 0; i < 6; i++) air[i] = new double[] { 2000 + i * 1500, 2500 + (i % 3) * 2500, 1400, i * 1.1, -1000 };
		for (int t = 0; t < ticks; t++) {
			budget.beginTick();
			chart.now = t;
			long g0 = p.shipGenMain(), w0 = w.calls;
			for (Ship s : ships) {
				s.st.set(s.m.x, s.m.z, s.m.heading, s.m.vFwd, s.m.wy);
				if (s.route == null) {
					if (s.search == null) s.search = ShipNavPlanner.plan(map, s.hull, s.m.x, s.m.z, s.legs[s.leg][0], s.legs[s.leg][1]);
					s.search.step(budget);
					if (s.search.done()) { s.route = s.search.route(); s.fol.setRoute(s.route); s.search = null; }
					s.m.tick(0, 0);
					continue;
				}
				List<ShipNavContact> others = new ArrayList<>();
				for (Ship o : ships) if (o != s) others.add(new ShipNavContact().set(o.id, o.m.x, o.m.z, 0, 0, 20.0, true, false));
				ShipNavCommand c = s.fol.follow(s.st, others, map, budget, s.hull.cruise);
				s.m.tick(c.thrust, c.pivot);
				if (c.replan) { s.replans++; s.route = null; continue; } // ShipPilot plans again from here
				double clr = w.depth(s.m.x, s.m.z) >= 8.0 ? 1 : -1;
				if (clr < s.minClear) s.minClear = clr;
				if (s.fol.arrived()) { s.arrivals++; s.leg = (s.leg + 1) % s.legs.length; s.route = null; }
			}
			perTickShip[t] = (int) (p.shipGenMain() - g0);
			long a0 = w.calls;
			// virtual aircraft (CampaignTerrain.clearStep high-altitude branch, async height service assumed empty): a probe every 100 ticks
			for (double[] a : air) {
				double ang = a[3] + t * 5.0 / a[2];
				double x = a[0] + Math.cos(ang) * a[2], z = a[1] + Math.sin(ang) * a[2];
				if (t - a[4] < 100) continue;
				airAsks++;
				if (!p.air().budget(t)) { airDeferred++; continue; }
				int cx = Math.floorDiv((int) Math.floor(x), 64) * 64 + 32, cz = Math.floorDiv((int) Math.floor(z), 64) * 64 + 32;
				p.genHeight(cx, cz, 1, t);
				airProbes++;
				a[4] = t;
			}
			perTickAir[t] = (int) (w.calls - a0);
		}
		int[] sorted = perTickShip.clone();
		Arrays.sort(sorted);
		long sum = 0;
		for (int v : perTickShip) sum += v;
		long airSum = 0;
		for (int v : perTickAir) airSum += v;
		int arrivals = 0, replans = 0;
		double minClear = Double.POSITIVE_INFINITY;
		for (Ship s : ships) { arrivals += s.arrivals; replans += s.replans; minClear = Math.min(minClear, s.minClear); }
		return String.format(Locale.ROOT,
			"{\"ticks\":%d,\"shipGenSum\":%d,\"shipGenAvg\":%.3f,\"shipGenP95\":%d,\"shipGenMax\":%d,\"airGenSum\":%d,\"airAsks\":%d,\"airProbes\":%d,\"airDeferred\":%d,"
				+ "\"answers\":%d,\"nan\":%d,\"wrong\":%d,\"hash\":\"%x\",\"arrivals\":%d,\"replans\":%d,\"grounded\":%b,\"blocks\":%d,\"clears\":%d,\"stats\":%s}",
			ticks, sum, sum / (double) ticks, sorted[(int) (ticks * 0.95)], sorted[ticks - 1], airSum, airAsks, airProbes, airDeferred,
			chart.answers, chart.nan, chart.wrong, chart.hash, arrivals, replans, minClear < 0, map.blockCount(), p.clears(), p.stats());
	}

	// ------------------------------------------------------------------------------------------------ unit checks

	static final class SyncGen implements ShipDepthGen {
		final World w;
		long probes, charges, offers, mism;
		boolean accept = true;
		final List<int[]> offered = new ArrayList<>();
		SyncGen(World w) { this.w = w; }
		public double probe(int x, int z) { probes++; return w.gen(x, z, 0); }
		public boolean offer(int x, int z) { offers++; if (accept) offered.add(new int[] { x, z }); return accept; }
		public void charge() { charges++; }
		public void mismatch(int x, int z, double a, double b) { mism++; }
	}

	static String unit() {
		StringBuilder out = new StringBuilder("{");
		World w = archipelago();
		// 1. book budget: 100 distinct cells in one tick -> 24 known, 76 NaN, 76 offered; same cells next tick -> 24 more (worker answers)
		{
			ShipDepthBook b = new ShipDepthBook(64 + 1);
			ShipDepthTally t = new ShipDepthTally(24);
			SyncGen g = new SyncGen(w);
			int known = 0, nan = 0;
			for (int i = 0; i < 100; i++) { double f = b.floorY(i * 8, 0, 1, t, g); if (Double.isNaN(f)) nan++; else known++; }
			for (int[] o : g.offered) b.ready(o[0], o[1], w.gen(o[0], o[1], 0));
			long syncBefore = g.probes;
			int known2 = 0;
			for (int i = 0; i < 100; i++) if (!Double.isNaN(b.floorY(i * 8, 0, 2, t, g))) known2++;
			out.append(String.format(Locale.ROOT, "\"budget\":{\"known\":%d,\"nan\":%d,\"offers\":%d,\"charges\":%d,\"known2\":%d,\"sync2\":%d},",
				known, nan, g.offered.size(), g.charges, known2, g.probes - syncBefore));
		}
		// 1b. 11-06 time cap: a 1 ns allowance lets the first probe of a tick through and sends the rest to the worker; a new tick resets it
		{
			ShipDepthBook b = new ShipDepthBook(64 + 1);
			ShipDepthTally t = new ShipDepthTally(24, 1L);
			SyncGen g = new SyncGen(w);
			int known = 0, known2 = 0;
			for (int i = 0; i < 100; i++) if (!Double.isNaN(b.floorY(i * 8, 0, 1, t, g))) known++;
			for (int i = 200; i < 300; i++) if (!Double.isNaN(b.floorY(i * 8, 0, 2, t, g))) known2++;
			out.append(String.format(Locale.ROOT, "\"timecap\":{\"known\":%d,\"known2\":%d,\"offers\":%d},", known, known2, g.offered.size()));
		}
		// 2. self check: a worker that is off by one is caught within SELF_CHECK answers and dropped; no wrong value is ever returned
		{
			ShipDepthBook b = new ShipDepthBook(4096);
			ShipDepthTally t = new ShipDepthTally(1 << 30);
			SyncGen g = new SyncGen(w);
			int wrong = 0;
			ShipDepthTally none = new ShipDepthTally(0);
			for (int i = 0; i < 300; i++) b.floorY(i * 8, 0, 4, none, g); // over the allowance: offered to the worker
			for (int[] o : g.offered) b.ready(o[0], o[1], w.gen(o[0], o[1], 0) + 1);
			for (int i = 0; i < 300; i++) { double f = b.floorY(i * 8, 0, 5, t, g); if (f != w.gen(i * 8 + 4, 4, 0)) wrong++; }
			out.append(String.format(Locale.ROOT, "\"selfcheck\":{\"wrong\":%d,\"mismatch\":%d,\"off\":%b},", wrong, g.mism, b.workerOff()));
		}
		// 3. LRU: a region used every round survives a sweep over 4x the capacity; the old map clear would have lost it
		{
			ShipDepthBook b = new ShipDepthBook(256);
			ShipDepthTally t = new ShipDepthTally(1 << 30);
			SyncGen g = new SyncGen(w);
			b.floorY(0, 0, 0, t, g);
			long p0 = g.probes;
			for (int k = 1; k <= 1024; k++) { b.floorY(k * 128, 0, k, t, g); b.floorY(0, 0, k, t, g); }
			out.append(String.format(Locale.ROOT, "\"lru\":{\"hotReprobed\":%d,\"evicted\":%d,\"regions\":%d},", g.probes - p0 - 1024, b.evicted, b.regions()));
		}
		// 4. memo generations: after 3 turnovers the last `limit` keys are all still there; values exact
		{
			CampaignPeek.Memo m = new CampaignPeek.Memo(1000);
			int lost = 0, wrong = 0;
			for (int k = 0; k < 4500; k++) m.put(k * 7919L, k * 3);
			for (int k = 3500; k < 4500; k++) { int v = m.get(k * 7919L); if (v == CampaignPeek.Memo.absent()) lost++; else if (v != k * 3) wrong++; }
			// a key kept in use survives every turnover
			CampaignPeek.Memo h = new CampaignPeek.Memo(1000);
			h.put(-5L, 42);
			int hotLost = 0;
			for (int k = 0; k < 20000; k++) { h.put(k, k); if (k % 500 == 0 && h.get(-5L) != 42) hotLost++; }
			out.append(String.format(Locale.ROOT, "\"memo\":{\"lostRecent\":%d,\"wrong\":%d,\"turnovers\":%d,\"hotLost\":%d,\"size\":%d}", lost, wrong, m.turnovers(), hotLost, m.size()));
		}
		return out.append("}").toString();
	}

	// ------------------------------------------------------------------------------------------------ spawn pacing

	/** One hull waiting to become real: blueprint, TAOV cost (ms), formation group (0 = none), when it becomes a candidate (tick). */
	static final class Cand {
		final int id, group;
		final String bp;
		final boolean ship;
		final long ms, from;
		long spawnedAt = -1;
		Cand(int id, String bp, boolean ship, long ms, int group, long from) { this.id = id; this.bp = bp; this.ship = ship; this.ms = ms; this.group = group; this.from = from; }
	}

	/**
	 * The campaign tick on a simulated clock: light work 8 ms every tick, a node placement (40 ms heavy, asks the budget) on every seventh
	 * schedule round, schedule() every 20 ticks with spawn_gap 20, tries 3, formation mates as CampaignBodies does. `paced` adds
	 * CampaignSpawnPace + CampaignBudget.fresh/spike exactly as wired in CampaignBodies.schedule.
	 */
	static String runPace(boolean paced, List<Cand> all, int ticks) {
		CampaignPeek.Pace pace = new CampaignPeek.Pace();
		long nextSpawn = 0;
		int hold = 0;
		double behind = 0, maxBehind = 0, maxTick = 0;
		int over500 = 0, maxHeavyPerTick = 0, maxSpawnsPerTick = 0, baseDeferred = 0, basesRun = 0;
		long maxSpawnMsPerTick = 0;
		List<Integer> order = new ArrayList<>();
		long lastSpawn = 0;
		for (long clock = 1; clock <= ticks; clock++) {
			double used = 8; // light per-tick work (ms)
			boolean heavyDone = false, spiked = false;
			if (hold > 0) hold--;
			int heavyThisTick = 0, spawnsThisTick = 0;
			long spawnMs = 0;
			if (clock % 20 == 0) {
				// CampaignBases: node placement every third round (heavy, asks take())
				if ((clock / 20) % 7 == 3) {
					boolean ok = !(hold > 0 && paced) && !(heavyDone && (spiked || used >= 6));
					if (ok) { heavyDone = true; used += 40; basesRun++; } else baseDeferred++;
				}
				// schedule()
				if (clock >= nextSpawn) {
					List<Cand> cands = new ArrayList<>();
					for (Cand c : all) if (c.spawnedAt < 0 && c.from <= clock) cands.add(c);
					int tries = 0, formation = 0;
					for (Cand u : cands) {
						if (formation != 0 && u.group != formation) continue;
						if (paced) {
							boolean fresh = !(hold > 0) && !heavyDone && !spiked;
							int r = pace.admit(clock, u.bp, u.ship, formation != 0, fresh);
							if (r != CampaignPeek.Pace.ok()) { if (formation != 0) continue; break; }
						}
						if (tries++ >= 3) break;
						if (formation == 0) {
							boolean ok = !(paced && hold > 0) && !(heavyDone && (spiked || used >= 6));
							if (!ok) break;
							heavyDone = true;
						}
						u.spawnedAt = clock;
						order.add(u.id);
						used += u.ms;
						spawnMs += u.ms;
						spawnsThisTick++;
						if (u.ms >= 250) heavyThisTick++;
						lastSpawn = clock;
						if (paced) {
							int h = pace.spawned(clock, u.bp, u.ms * 1_000_000L);
							if (h > 0) { heavyDone = true; spiked = true; hold = Math.max(hold, h); }
						}
						nextSpawn = clock + 20;
						if (u.group == 0) break;
						formation = u.group;
					}
				}
			}
			used += 4; // the rest of the server tick
			maxTick = Math.max(maxTick, used);
			if (used > 500) over500++;
			behind = Math.max(0, behind + used - 50);
			maxBehind = Math.max(maxBehind, behind);
			maxHeavyPerTick = Math.max(maxHeavyPerTick, heavyThisTick);
			maxSpawnsPerTick = Math.max(maxSpawnsPerTick, spawnsThisTick);
			maxSpawnMsPerTick = Math.max(maxSpawnMsPerTick, spawnMs);
		}
		int spawned = 0;
		for (Cand c : all) if (c.spawnedAt >= 0) spawned++;
		StringBuilder ord = new StringBuilder("[");
		for (int i = 0; i < order.size(); i++) ord.append(i == 0 ? "" : ",").append(order.get(i));
		return String.format(Locale.ROOT,
			"{\"spawned\":%d,\"order\":%s,\"maxTickMs\":%.0f,\"ticksOver500\":%d,\"maxBehindMs\":%.0f,\"maxHeavyPerTick\":%d,\"maxSpawnsPerTick\":%d,\"maxSpawnMsPerTick\":%d,\"lastSpawn\":%d,\"basesRun\":%d,\"basesDeferred\":%d}",
			spawned, ord.append("]"), maxTick, over500, maxBehind, maxHeavyPerTick, maxSpawnsPerTick, maxSpawnMsPerTick, lastSpawn, basesRun, baseDeferred);
	}

	/** A reinforcement wave like 10-30: two big ships close behind each other, fighters, a 4-bomber formation (360 ms each), a transport. */
	static List<Cand> wave() {
		List<Cand> c = new ArrayList<>();
		c.add(new Cand(1, "default:ship-big", true, 1400, 0, 100));
		c.add(new Cand(2, "default:ship-big", true, 1400, 0, 100));
		c.add(new Cand(3, "default:ship-mid", true, 900, 0, 120));
		c.add(new Cand(4, "default:noxes-FOX3", false, 60, 0, 140));
		c.add(new Cand(5, "default:noxes-FOX3", false, 60, 0, 140));
		for (int i = 0; i < 4; i++) c.add(new Cand(6 + i, "default:il28", false, 140, 7, 300));
		c.add(new Cand(10, "default:ch53-2", false, 200, 0, 300));
		for (int i = 0; i < 4; i++) c.add(new Cand(11 + i, "default:tu22", false, 360, 9, 700));
		c.add(new Cand(15, "default:ship-big", true, 1400, 0, 900));
		return c;
	}

	static String pace() {
		return "{\"old\":" + runPace(false, wave(), 3000) + ",\"new\":" + runPace(true, wave(), 3000) + "}";
	}

	static String paceUnit() {
		StringBuilder o = new StringBuilder("{");
		// a big ship never seen yet waits for a fresh tick, but not forever
		CampaignPeek.Pace p = new CampaignPeek.Pace();
		int waited = 0;
		long went = -1;
		for (long c = 1; c <= 400 && went < 0; c++) { if (p.admit(c, "s", true, false, false) == CampaignPeek.Pace.ok()) went = c; else waited++; }
		o.append(String.format(Locale.ROOT, "\"starve\":{\"waited\":%d,\"wentAt\":%d,\"limit\":%d},", waited, went, CampaignPeek.Pace.starve()));
		// after a 1400 ms spawn: cooldown for the next one, a mate of the same tick waits too
		CampaignPeek.Pace q = new CampaignPeek.Pace();
		int first = q.admit(20, "big", true, false, true);
		int hold = q.spawned(20, "big", 1_400_000_000L);
		int mate = q.admit(20, "fighter", false, true, true);
		int next = q.admit(40, "fighter", false, false, true);
		long cool = q.coolUntil();
		int after = q.admit(cool, "fighter", false, false, true);
		o.append(String.format(Locale.ROOT, "\"after\":{\"first\":%d,\"hold\":%d,\"mateSameTick\":%d,\"next20\":%d,\"coolUntil\":%d,\"atCool\":%d},", first, hold, mate, next, cool, after));
		// light formation mates share a tick up to TICK_SPAWN_NS
		CampaignPeek.Pace r = new CampaignPeek.Pace();
		int n = 0;
		for (int i = 0; i < 6; i++) { if (r.admit(60, "b", false, i > 0, true) != CampaignPeek.Pace.ok()) break; r.spawned(60, "b", 90_000_000L); n++; }
		o.append(String.format(Locale.ROOT, "\"mates\":{\"sameTick\":%d},", n));
		// a big hull never follows another spawn in the same tick, even when the budget calls the tick fresh
		CampaignPeek.Pace h = new CampaignPeek.Pace();
		int light = h.admit(80, "fighter", false, false, true);
		h.spawned(80, "fighter", 60_000_000L);
		int big = h.admit(80, "ship", true, false, true);
		o.append(String.format(Locale.ROOT, "\"heavyAfterLight\":{\"light\":%d,\"big\":%d},", light, big));
		// nothing follows a heavy spawn in its tick, not even a light mate that would fit under TICK_SPAWN_NS
		CampaignPeek.Pace k = new CampaignPeek.Pace();
		k.admit(100, "ship", true, false, true);
		k.spawned(100, "ship", 260_000_000L);
		o.append(String.format(Locale.ROOT, "\"mateAfterHeavy\":%d", k.admit(100, "fighter", false, true, true)));
		return o.append("}").toString();
	}

	public static void main(String[] args) {
		String mode = args.length > 0 ? args[0] : "terrain";
		int ticks = args.length > 1 ? Integer.parseInt(args[1]) : 24000;
		String r;
		switch (mode) {
			case "terrain": {
				World a = archipelago(), b = archipelago();
				String old = runTerrain(new OldPipe(a, 100_000, 200_000), a, ticks);
				String neu = runTerrain(new NewPipe(b, 2048, 100_000, new FakeWorker(b, 2, 512, 7)), b, ticks);
				r = "{\"old\":" + old + ",\"new\":" + neu + "}";
				break;
			}
			case "identity": {
				// no eviction anywhere: old never clears, new never evicts; the worker answers with random latency
				World a = archipelago(), b = archipelago(), c = archipelago();
				String old = runTerrain(new OldPipe(a, Integer.MAX_VALUE, Integer.MAX_VALUE), a, ticks);
				String neu = runTerrain(new NewPipe(b, 1 << 20, 1 << 22, new FakeWorker(b, 3, 64, 11)), b, ticks);
				String noWorker = runTerrain(new NewPipe(c, 1 << 20, 1 << 22, null), c, ticks);
				r = "{\"old\":" + old + ",\"new\":" + neu + ",\"noWorker\":" + noWorker + "}";
				break;
			}
			case "corrupt": {
				World b = archipelago();
				FakeWorker fw = new FakeWorker(b, 2, 512, 5);
				fw.corrupt = true;
				r = runTerrain(new NewPipe(b, 2048, 100_000, fw), b, ticks);
				break;
			}
			case "unit": r = unit(); break;
			case "pace": r = pace(); break;
			case "paceunit": r = paceUnit(); break;
			default: throw new IllegalArgumentException(mode);
		}
		System.out.println(r);
	}
}
