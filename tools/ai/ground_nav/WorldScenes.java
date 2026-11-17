import java.util.ArrayList;
import java.util.List;

/**
 * GV-20 (user 11-05 "按 mod 道路生成训练驾驶寻路：野外道路遭遇、城镇遭遇、首都遭遇"): march scenarios on worlds the real generators built
 * ({@link WorldGrid}; exported by {@code tools/ai/ground_world}): along a field road over a bridge, through a tunnel, over the steel truss
 * sea bridge, along an embankment and a long cut; into a town from where its main street meets the road to the street nearest its
 * middle; into the capital to its round square and round the square to the far avenue. Start and goal on the road's / street's centre,
 * start heading along it. Picks are by line id and sample index of the exported meta (the generators are deterministic; the test exports
 * the worlds from the current generator code each run). Empty when no world folder is set ({@code -Dgw.dir}).
 */
final class WorldScenes {
	private WorldScenes() {
	}

	/** Road worlds: river (bridge), ridge (tunnel), strait (truss sea bridge + viaducts), hills (embankment, long cut). */
	static final String[] WORLDS = {"road-river", "road-ridge", "road-strait", "road-hills", "city-mc-river-hills", "city-capital"};

	static boolean available() {
		for (String w : WORLDS) if (!WorldGrid.has(w)) return false;
		return true;
	}

	/** Nav heading (0 = +Z, π/2 = +X) along a line at sample i. */
	static double heading(int[] xs, int[] zs, int i) {
		int j = Math.min(xs.length - 1, i + 6), k = Math.max(0, j - 12);
		return Math.atan2(xs[j] - xs[k], zs[j] - zs[k]);
	}

	static WorldGrid.Line line(String world, int id) {
		for (WorldGrid.Line l : WorldGrid.lines(world)) if (l.id == id) return l;
		throw new IllegalStateException(world + ": no line " + id);
	}

	/** The crop: the samples' box grown by {@code margin}. */
	static SynthTerrain crop(String world, int[] xs, int[] zs, int i0, int i1, int margin) {
		int ax = Integer.MAX_VALUE, az = Integer.MAX_VALUE, bx = Integer.MIN_VALUE, bz = Integer.MIN_VALUE;
		for (int i = Math.min(i0, i1); i <= Math.max(i0, i1); i++) {
			ax = Math.min(ax, xs[i]);
			az = Math.min(az, zs[i]);
			bx = Math.max(bx, xs[i]);
			bz = Math.max(bz, zs[i]);
		}
		return WorldGrid.load(world, ScenarioLib.FORD, ax - margin, az - margin, bx + margin + 1, bz + margin + 1);
	}

	/** A march along a built road from sample i0 to i1 of a line. */
	static Scenario road(String name, String world, int lineId, int i0, int i1, double timeLimit) {
		WorldGrid.Line l = line(world, lineId);
		Scenario s = new Scenario(name);
		s.terrain = crop(world, l.x, l.z, i0, i1, 64);
		double h = heading(l.x, l.z, i0);
		if (i1 < i0) h += Math.PI;
		s.vehicle(l.x[i0] + 0.5, l.z[i0] + 0.5, h, l.x[i1] + 0.5, l.z[i1] + 0.5);
		s.timeLimit = timeLimit;
		s.maxRatio = -1;
		s.minClear = -1;
		s.note = world + " line " + lineId + " " + i0 + ".." + i1;
		return s;
	}

	/** A town march: from sample {@code from} of its main street (the first laid, from where the road arrives) to a goal cell. */
	static Scenario town(String name, String world, int from, double gx, double gz, double timeLimit) {
		WorldGrid.Street main = WorldGrid.streets(world).get(0);
		Scenario s = new Scenario(name);
		s.terrain = WorldGrid.load(world, ScenarioLib.FORD);
		s.vehicle(main.x[from] + 0.5, main.z[from] + 0.5, heading(main.x, main.z, from), gx, gz);
		s.timeLimit = timeLimit;
		s.maxRatio = -1;
		s.minClear = -1;
		s.note = world + " main street " + from;
		return s;
	}

	/** The street sample nearest (x, z) (any street): {x, z}. */
	static double[] nearestStreet(String world, double x, double z) {
		double best = Double.POSITIVE_INFINITY;
		double[] out = null;
		for (WorldGrid.Street st : WorldGrid.streets(world))
			for (int i = 0; i < st.n(); i++) {
				double d = Math.hypot(st.x[i] - x, st.z[i] - z);
				if (d < best) {
					best = d;
					out = new double[] {st.x[i] + 0.5, st.z[i] + 0.5};
				}
			}
		return out;
	}

	/**
	 * The march scenarios (T-72); {@link #car} gives the wheeled IFV's twins ("car_" + name). Road picks (exported meta, see the card):
	 * river line 4 bridge at 471..490; ridge line 1 tunnel inside the cut 280..446; strait line 1 viaducts 72..145 / 576..659 and the
	 * truss 146..575; hills line 1 embankments 152..177, line 5 cut 19..115 (from sample 25: 0..19 is the unbuilt apron of the node on the hill above).
	 */
	static List<Scenario> marches() {
		List<Scenario> l = new ArrayList<>();
		if (!available()) return l;
		l.add(road("w_bridge", "road-river", 4, 400, 560, 120));
		l.add(road("w_tunnel", "road-ridge", 1, 230, 500, 150));
		// the truss and on over its joint with the east viaduct (575, a 45° bend) onto the viaduct (620); before RD-10 the generator left two
		// deck columns on the outer side of that bend unlaid, too narrow for either hull, and this march ended at the truss's east end (560)
		l.add(road("w_truss", "road-strait", 1, 30, 620, 300));
		l.add(road("w_fill", "road-hills", 1, 110, 220, 100));
		l.add(road("w_cut", "road-hills", 5, 25, 300, 160));
		double[] tc = WorldGrid.city("city-mc-river-hills");
		double[] g = nearestStreet("city-mc-river-hills", tc[0], tc[1]);
		l.add(town("w_town", "city-mc-river-hills", 12, g[0], g[1], 200));
		double[] cc = WorldGrid.city("city-capital");
		// the round square: its ring road (radius ~ squareRadius - 5) on the side the main street arrives; then right round to the far side
		double sx = cc[5], sz = cc[6], sr = cc[7], entry = cc[3];
		double rr = Math.max(8, sr - 5);
		l.add(town("w_capital", "city-capital", 12, sx + Math.cos(entry) * rr + 0.5, sz + Math.sin(entry) * rr + 0.5, 240));
		Scenario ring = town("w_ring", "city-capital", 12, sx - Math.cos(entry) * rr + 0.5, sz - Math.sin(entry) * rr + 0.5, 300);
		l.add(ring);
		return l;
	}

	/** The wheeled IFV twin of a march (fresh terrain copy: scenarios run in parallel and the nav / sim may edit it). */
	static List<Scenario> carMarches() {
		List<Scenario> l = new ArrayList<>();
		for (Scenario s : marches()) {
			s.name = "car_" + s.name;
			l.add(s);
		}
		return l;
	}

	/** GV-RG: the TK-020 reference towns (CITY-46; exported as "city-" + name by {@code ground_worlds.py --refs}). */
	static final String[] TOWN_REFS = {"plain", "hill", "coast", "riverside", "valley", "mc-river", "mc-river-hills", "mc-hills", "mc-coast", "bay",
			"estuary", "capital"};

	/**
	 * GV-RG town tour (user 11-17: AI vehicles in every reference town): per exported reference town, "tour_" + name + "_in" from sample 12
	 * of its main street (where the road arrives) to the street sample nearest its centre, and "_x" from there across the town to the street
	 * sample farthest from the entry (same street level, 5 samples off a street's ends, 20 inside the town's radius). Every start and goal
	 * has a T-72's room ({@link #roomy}: TK-020 "站得下", centre 4.25 m off any hard column, and level ground). Time limit 60 s + 2 s
	 * a metre of straight line (a scorecard, not a race). {@code car}: the wheeled IFV's twins ("car_" prefix). Towns not exported, or not
	 * in {@code -Dtour.towns=a,b} when set, are left out (each scenario loads its whole town: one town a JVM keeps the memory down).
	 */
	static List<Scenario> tours(boolean car) {
		List<Scenario> l = new ArrayList<>();
		String pre = car ? "car_" : "";
		String only = System.getProperty("tour.towns");
		for (String t : TOWN_REFS) {
			String w = "city-" + t;
			if (!WorldGrid.has(w) || only != null && !java.util.Arrays.asList(only.split(",")).contains(t)) continue;
			List<WorldGrid.Street> st = WorldGrid.streets(w);
			double[] c = WorldGrid.city(w);
			if (st.isEmpty() || c == null) continue;
			SynthTerrain probe = WorldGrid.load(w, ScenarioLib.FORD);
			probe.computeHardDist();
			WorldGrid.Street main = st.get(0);
			int from = Math.min(12, main.n() - 1);
			while (from < main.n() - 1 && !roomy(probe, main.x[from] + 0.5, main.z[from] + 0.5)) from++;
			int[] mid = nearestSample(st, c[0], c[1], Integer.MIN_VALUE, probe);
			if (mid == null) continue;
			WorldGrid.Street ms = st.get(mid[0]);
			l.add(fromStreet(pre + "tour_" + t + "_in", w, main, from, ms.x[mid[1]] + 0.5, ms.z[mid[1]] + 0.5));
			int[] far = farthestSample(st, main.x[from], main.z[from], c[0], c[1], c[2] - 20, ms.level[mid[1]], probe);
			if (far == null) continue;
			WorldGrid.Street fs = st.get(far[0]);
			l.add(fromStreet(pre + "tour_" + t + "_x", w, ms, mid[1], fs.x[far[1]] + 0.5, fs.z[far[1]] + 0.5));
		}
		return l;
	}

	/** A march from sample i of a street (heading along it) to (gx, gz), on the whole exported world. */
	static Scenario fromStreet(String name, String world, WorldGrid.Street s, int i, double gx, double gz) {
		Scenario sc = new Scenario(name);
		sc.terrain = WorldGrid.load(world, ScenarioLib.FORD);
		sc.vehicle(s.x[i] + 0.5, s.z[i] + 0.5, heading(s.x, s.z, i), gx, gz);
		sc.timeLimit = 60 + 2.0 * Math.hypot(gx - s.x[i] - 0.5, gz - s.z[i] - 0.5);
		sc.maxRatio = -1;
		sc.minClear = -1;
		sc.note = world + " street sample " + s.x[i] + "," + s.z[i] + " -> " + (int) gx + "," + (int) gz;
		return sc;
	}

	/** A T-72's room (m from its centre to the nearest hard column): GV-2's clearance 3.75 + half a cell, as CityTankChecks (TK-020). */
	static final double ROOM = 4.25;

	/**
	 * Whether a T-72 has room at (x, z): {@link #ROOM} off any hard column, and no column within ROOM more than 1.5 m above or below the
	 * spot's own (the capital's square statue is exported as open ground 21 m high on the avenue's centreline; a hull started against it is
	 * lifted onto it by the bench's ground contact - not a start a tank is ever put at).
	 */
	static boolean roomy(SynthTerrain t, double x, double z) {
		if (t.clearance(x, z) < ROOM) return false;
		int bx = (int) Math.floor(x), bz = (int) Math.floor(z), r = (int) Math.ceil(ROOM);
		if (!t.inside(bx, bz)) return false;
		double h0 = t.hgt[t.idx(bx, bz)];
		for (int dz = -r; dz <= r; dz++)
			for (int dx = -r; dx <= r; dx++) {
				if (dx * dx + dz * dz > ROOM * ROOM || !t.inside(bx + dx, bz + dz)) continue;
				if (Math.abs(t.hgt[t.idx(bx + dx, bz + dz)] - h0) > 1.5) return false;
			}
		return true;
	}

	/** {street index, sample index} of the roomy sample nearest (x, z), 5 samples off the street's ends ({@code level}: any when MIN_VALUE). */
	static int[] nearestSample(List<WorldGrid.Street> st, double x, double z, int level, SynthTerrain probe) {
		int[] best = null;
		double bd = Double.POSITIVE_INFINITY;
		for (int k = 0; k < st.size(); k++) {
			WorldGrid.Street s = st.get(k);
			for (int i = 5; i < s.n() - 5; i++) {
				if (level != Integer.MIN_VALUE && s.level[i] != level || !roomy(probe, s.x[i] + 0.5, s.z[i] + 0.5)) continue;
				double d = Math.hypot(s.x[i] - x, s.z[i] - z);
				if (d < bd) {
					bd = d;
					best = new int[] {k, i};
				}
			}
		}
		return best;
	}

	/** {street, sample} farthest from (x, z) among roomy samples on {@code level}, within {@code r} of (cx, cz), 5 off the ends; null none. */
	static int[] farthestSample(List<WorldGrid.Street> st, double x, double z, double cx, double cz, double r, int level, SynthTerrain probe) {
		int[] best = null;
		double bd = -1;
		for (int k = 0; k < st.size(); k++) {
			WorldGrid.Street s = st.get(k);
			for (int i = 5; i < s.n() - 5; i++) {
				if (s.level[i] != level || Math.hypot(s.x[i] - cx, s.z[i] - cz) > r || !roomy(probe, s.x[i] + 0.5, s.z[i] + 0.5)) continue;
				double d = Math.hypot(s.x[i] - x, s.z[i] - z);
				if (d > bd) {
					bd = d;
					best = new int[] {k, i};
				}
			}
		}
		return best;
	}
}
