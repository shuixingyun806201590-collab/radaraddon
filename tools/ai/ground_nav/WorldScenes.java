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
}
