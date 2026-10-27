"""SH-NAV ship navigation (card docs/ai/tasks/2026-10-27-sh-nav-ship-pathfinding.md, section 4).

Compiles ai/ship/nav/** with ShipHelmModel and TacV (javac --release 17, no Minecraft types), then runs closed-loop scenarios on
synthetic analytic terrain: every hull is ShipHelmModel.xgetl() (radius 20 m, draft 8, cruise 10 m/s, pivot 0.3), the loop runs at
20 Hz with three physics steps a tick, the ship brain sees terrain only through ShipDepthSource under the shared ShipNavBudget.
  a archipelago A->B (no grounding, length <= 1.3 x an independent shortest route)   b 120 m x 800 m channel
  c U-shaped bay (goes round, never into the bay)   d reefs (depth < draft, invisible)   e unknown (NaN) area
  f head-on on one line and f2 crossing (gap >= radii + 20 m, both arrive < 300 s)
  g flagship + 3 escorts: wedge over 3 km of open water, column through the channel, wedge again within 120 s
  h guard: order straight at the shore / at a ship / a safe order (<= 5 degrees deviation)
  i four ships planning ~8 km at once: terrain queries <= 512 and expansions <= 4000 per tick, average / max printed
  j determinism: two runs give byte-identical output
Section 4.2: the mutation runs (terrain margins all 0 -> d grounds; contact look-ahead 0 -> f collides) must FAIL.
Section 4.3: source constraints (no Minecraft / Forge / VS imports, no lambdas / anonymous classes / method references, top-level
classes only). Section 4.4: docs/ai/assets/ship_nav/ship_nav_scenarios.png plots a, c and g from this run's data.
Usage: python tools/ai/test_ship_nav.py [--no-plot] [--keep DIR]
"""
import json
import math
import os
import re
import shutil
import statistics
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src/main/java/com/yourname/radaraddon"
NAV = SRC / "ai/ship/nav"
PNG = ROOT / "docs/ai/assets/ship_nav/ship_nav_scenarios.png"
PASS = FAIL = 0
REPORT = []


def check(ok, what):
    global PASS, FAIL
    if ok:
        PASS += 1
        print("PASS", what)
    else:
        FAIL += 1
        print("FAIL", what)


def note(line):
    REPORT.append(line)
    print("  ..", line)


def javac():
    home = os.environ.get("JAVA_HOME")
    for cand in ([Path(home) / "bin"] if home else []) + [Path(p).parent for p in filter(None, [shutil.which("javac")])]:
        for exe in ("javac", "javac.exe"):
            if (cand / exe).exists():
                return cand / exe, cand / exe.replace("javac", "java")
    return None, None


# The closed-loop harness (plain Java 17, default package). Terrain is analytic: deep water 40 m, circular islands and land
# rectangles with a 30 m shore slope, reefs (flat shallow discs), NaN rectangles. Ships move with ShipHelmModel.xgetl(); the brain is
# ShipNavPlanner / ShipNavFollower / ShipNavGuard / ShipNavFormation exactly as the game side will call them.
HARNESS = r"""import com.yourname.radaraddon.ai.ship.ShipHelmModel;
import com.yourname.radaraddon.ai.ship.nav.*;
import java.util.ArrayList;
import java.util.List;

/** Synthetic analytic terrain: deep water (40 m) with islands, land rectangles, reefs and unknown rectangles. */
class Terrain implements ShipDepthSource {
	static final double SEA = 63.0, DEEP = 40.0, LAND = 6.0;
	double slope = 30.0;
	final List<double[]> circles = new ArrayList<>();   // cx, cz, r
	final List<double[]> rects = new ArrayList<>();     // x0, z0, x1, z1
	final List<double[]> reefs = new ArrayList<>();     // cx, cz, r, depth
	final List<double[]> unknown = new ArrayList<>();   // x0, z0, x1, z1
	long queries;

	Terrain island(double cx, double cz, double r) { circles.add(new double[] { cx, cz, r }); return this; }
	Terrain land(double x0, double z0, double x1, double z1) { rects.add(new double[] { x0, z0, x1, z1 }); return this; }
	Terrain reef(double cx, double cz, double r, double depth) { reefs.add(new double[] { cx, cz, r, depth }); return this; }
	Terrain nan(double x0, double z0, double x1, double z1) { unknown.add(new double[] { x0, z0, x1, z1 }); return this; }

	static double rectDist(double[] r, double x, double z) {
		double dx = Math.max(Math.max(r[0] - x, x - r[2]), 0.0), dz = Math.max(Math.max(r[1] - z, z - r[3]), 0.0);
		return Math.sqrt(dx * dx + dz * dz);
	}

	/** Distance to the nearest point where depth < draft (true shallow boundary); the shallow band is slope * draft / DEEP wide. */
	double trueClear(double x, double z, double draft) {
		double band = slope * draft / DEEP, best = Double.POSITIVE_INFINITY;
		for (double[] c : circles) best = Math.min(best, Math.hypot(x - c[0], z - c[1]) - c[2] - band);
		for (double[] r : rects) best = Math.min(best, rectDist(r, x, z) - band);
		for (double[] r : reefs) if (r[3] < draft) best = Math.min(best, Math.hypot(x - r[0], z - r[1]) - r[2]);
		return best;
	}

	boolean inUnknown(double x, double z, double radius) {
		for (double[] r : unknown) if (rectDist(r, x, z) < radius) return true;
		return false;
	}

	double floorAt(double x, double z) {
		double depth = DEEP;
		for (double[] c : circles) {
			double d = Math.hypot(x - c[0], z - c[1]) - c[2];
			depth = Math.min(depth, d <= 0 ? -LAND : DEEP * Math.min(1.0, d / slope));
		}
		for (double[] r : rects) {
			double d = rectDist(r, x, z);
			depth = Math.min(depth, d <= 0 ? -LAND : DEEP * Math.min(1.0, d / slope));
		}
		for (double[] r : reefs) if (Math.hypot(x - r[0], z - r[1]) <= r[2]) depth = Math.min(depth, r[3]);
		return SEA - depth;
	}

	public double floorY(int x, int z) {
		queries++;
		double wx = x + 0.5, wz = z + 0.5;
		for (double[] r : unknown) if (wx >= r[0] && wx <= r[2] && wz >= r[1] && wz <= r[3]) return Double.NaN;
		return Math.floor(floorAt(wx, wz));
	}

	/** 0 deep, 1 shallow (< draft), 2 land, 3 unknown. */
	int cls(double x, double z, double draft) {
		for (double[] r : unknown) if (x >= r[0] && x <= r[2] && z >= r[1] && z <= r[3]) return 3;
		double f = floorAt(x, z);
		if (f >= SEA) return 2;
		return SEA - f < draft ? 1 : 0;
	}
}

class Ship {
	final long id;
	final ShipHelmModel m = ShipHelmModel.xgetl();
	final ShipNavHull hull;
	final ShipNavFollower fol;
	final ShipNavState st = new ShipNavState();
	final ShipNavCommand last = new ShipNavCommand();
	ShipNavSearch search;
	ShipRoute route;
	int planTicks, replans;
	double minClear = Double.POSITIVE_INFINITY, minSep = Double.POSITIVE_INFINITY, dist, arrivedAt = -1, prevX, prevZ, goalX, goalZ;
	boolean unknownHit, member = true, friendly = true;
	final List<double[]> track = new ArrayList<>();
	final List<String> whys = new ArrayList<>();

	Ship(long id, double radius, double x, double z, double heading) {
		this.id = id;
		hull = ShipNavHull.xgetl(radius);
		fol = new ShipNavFollower(hull);
		m.x = x; m.z = z; m.heading = heading; prevX = x; prevZ = z;
	}

	double vx() { return Math.sin(m.heading) * m.vFwd + Math.cos(m.heading) * m.vSide; }
	double vz() { return Math.cos(m.heading) * m.vFwd - Math.sin(m.heading) * m.vSide; }

	void sync() { st.set(m.x, m.z, m.heading, m.vFwd, m.wy); }

	ShipNavContact contact() { return new ShipNavContact().set(id, m.x, m.z, vx(), vz(), hull.radius, friendly, member); }
}

/** Independent reference: Dijkstra on a 4 m grid of the true terrain with clearance = hull radius, then string-pulled. */
class Reference {
	static double length(Terrain t, double x0, double z0, double x1, double z1, double sx, double sz, double gx, double gz, double radius, double draft) {
		double cell = 4.0;
		int w = (int) Math.ceil((x1 - x0) / cell), h = (int) Math.ceil((z1 - z0) / cell);
		boolean[] ok = new boolean[w * h];
		for (int i = 0; i < w; i++) for (int j = 0; j < h; j++) ok[i * h + j] = t.trueClear(x0 + (i + 0.5) * cell, z0 + (j + 0.5) * cell, draft) >= radius && !t.inUnknown(x0 + (i + 0.5) * cell, z0 + (j + 0.5) * cell, radius);
		int si = (int) ((sx - x0) / cell), sj = (int) ((sz - z0) / cell), gi = (int) ((gx - x0) / cell), gj = (int) ((gz - z0) / cell);
		double[] dist = new double[w * h];
		int[] prev = new int[w * h];
		java.util.Arrays.fill(dist, Double.POSITIVE_INFINITY);
		java.util.Arrays.fill(prev, -1);
		java.util.PriorityQueue<double[]> pq = new java.util.PriorityQueue<>((a, b) -> Double.compare(a[0], b[0]));
		int s = si * h + sj, g = gi * h + gj;
		dist[s] = 0; pq.add(new double[] { 0, s });
		int[] DX = { 1, -1, 0, 0, 1, 1, -1, -1 }, DZ = { 0, 0, 1, -1, 1, -1, 1, -1 };
		while (!pq.isEmpty()) {
			double[] e = pq.poll();
			int n = (int) e[1];
			if (e[0] > dist[n]) continue;
			if (n == g) break;
			int i = n / h, j = n % h;
			for (int d = 0; d < 8; d++) {
				int ni = i + DX[d], nj = j + DZ[d];
				if (ni < 0 || nj < 0 || ni >= w || nj >= h) continue;
				int m = ni * h + nj;
				if (!ok[m]) continue;
				double nd = dist[n] + (d < 4 ? cell : cell * Math.sqrt(2));
				if (nd < dist[m]) { dist[m] = nd; prev[m] = n; pq.add(new double[] { nd, m }); }
			}
		}
		if (prev[g] < 0 && g != s) return -1;
		List<double[]> pts = new ArrayList<>();
		for (int n = g; n >= 0; n = prev[n]) pts.add(0, new double[] { x0 + (n / h + 0.5) * cell, z0 + (n % h + 0.5) * cell });
		// string pull on the true terrain
		double len = 0; int i = 0;
		while (i < pts.size() - 1) {
			int j = i + 1;
			while (j + 1 < pts.size() && los(t, pts.get(i), pts.get(j + 1), radius, draft)) j++;
			len += Math.hypot(pts.get(j)[0] - pts.get(i)[0], pts.get(j)[1] - pts.get(i)[1]);
			i = j;
		}
		return len;
	}

	static boolean los(Terrain t, double[] a, double[] b, double radius, double draft) {
		double l = Math.hypot(b[0] - a[0], b[1] - a[1]);
		int n = (int) Math.ceil(l / 2.0);
		for (int k = 0; k <= n; k++) {
			double x = a[0] + (b[0] - a[0]) * k / n, z = a[1] + (b[1] - a[1]) * k / n;
			if (t.trueClear(x, z, draft) < radius || t.inUnknown(x, z, radius)) return false;
		}
		return true;
	}
}

class Json {
	final StringBuilder sb = new StringBuilder();
	boolean first = true;
	Json obj() { sb.append('{'); first = true; return this; }
	Json end() { sb.append('}'); first = false; return this; }
	Json key(String k) { if (!first) sb.append(','); first = false; sb.append('"').append(k).append("\":"); return this; }
	Json num(double v) { if (Double.isNaN(v) || Double.isInfinite(v)) sb.append("null"); else sb.append(v); first = false; return this; }
	Json str(String v) { sb.append('"').append(v.replace("\\", "\\\\").replace("\"", "\\\"")).append('"'); first = false; return this; }
	Json bool(boolean v) { sb.append(v); first = false; return this; }
	Json arr() { sb.append('['); first = true; return this; }
	Json endArr() { sb.append(']'); first = false; return this; }
	Json sep() { if (!first) sb.append(','); first = false; return this; }
	Json nums(List<double[]> rows) { arr(); for (double[] r : rows) { sep(); arr(); for (double v : r) { sep(); num(v); } endArr(); } endArr(); return this; }
	Json nums(double[] v) { arr(); for (double x : v) { sep(); num(x); } endArr(); return this; }
	Json vals(List<double[]> rows) { return nums(rows); }
	public String toString() { return sb.toString(); }
}

public class ShipNavHarness {
	static String mutate = "";
	static final double RADIUS = 20.0, DRAFT = 8.0;

	static ShipNavMap newMap(Terrain t) {
		ShipNavMap map = new ShipNavMap(t, Terrain.SEA, 8.0);
		if (mutate.contains("terrain")) map.pointMargin = 0.0;
		return map;
	}

	static void mutateShip(Ship s) {
		if (mutate.contains("terrain")) { s.hull.margin = 0.0; s.fol.guard.terrainMargin = 0.0; s.fol.guard.lookAhead = 0.0; }
		// "ship": no look-ahead for contacts (horizons 0 s) and no ship margins
		if (mutate.contains("ship")) { s.fol.guard.shipMargin = 0.0; s.fol.guard.memberMargin = 0.0; s.fol.guard.horizonGiveWay = 0.0; s.fol.guard.horizonStandOn = 0.0; s.fol.guard.horizonMember = 0.0; }
	}

	static void mutateLayer(ShipNavMap map) {
		if (mutate.contains("terrain")) map.layer(DRAFT).depthMargin = 0.0;
	}

	/** Plans every ship's route (stepping all searches each tick, budget shared), returns the ticks used. */
	static int planAll(List<Ship> ships, ShipNavMap map, ShipNavBudget budget, int maxTicks) {
		int ticks = 0;
		boolean any = true;
		while (any && ticks < maxTicks) {
			budget.beginTick();
			ticks++;
			any = false;
			for (Ship s : ships) {
				if (s.search == null || s.search.done()) continue;
				s.search.step(budget);
				if (!s.search.done()) any = true;
				else { s.route = s.search.route(); s.planTicks = ticks; s.fol.setRoute(s.route); }
			}
		}
		return ticks;
	}

	/** Runs the closed loop; each tick every ship gets contacts of all others and follows its route (or seeks its slot via the callback). */
	interface Control { void order(Ship s, List<ShipNavContact> others, ShipNavMap map, ShipNavBudget budget, int tick); }

	static void simulate(List<Ship> ships, Terrain t, ShipNavMap map, ShipNavBudget budget, int ticks, Control ctl, Runnable perTick) {
		for (int k = 0; k < ticks; k++) {
			budget.beginTick();
			for (Ship s : ships) s.sync();
			for (Ship s : ships) {
				List<ShipNavContact> others = new ArrayList<>();
				for (Ship o : ships) if (o != s) others.add(o.contact());
				ctl.order(s, others, map, budget, k);
				s.m.tick(s.last.thrust, s.last.pivot);
			}
			double time = (k + 1) * 0.05;
			for (Ship s : ships) {
				double c = t.trueClear(s.m.x, s.m.z, DRAFT) - s.hull.radius;
				if (c < s.minClear) s.minClear = c;
				if (t.inUnknown(s.m.x, s.m.z, s.hull.radius)) s.unknownHit = true;
				s.dist += Math.hypot(s.m.x - s.prevX, s.m.z - s.prevZ);
				s.prevX = s.m.x; s.prevZ = s.m.z;
				for (Ship o : ships) if (o != s) { double sep = Math.hypot(s.m.x - o.m.x, s.m.z - o.m.z) - s.hull.radius - o.hull.radius; if (sep < s.minSep) s.minSep = sep; }
				if (s.fol.arrived() && s.arrivedAt < 0) s.arrivedAt = time;
				if (k % 20 == 0) s.track.add(new double[] { time, s.m.x, s.m.z, s.m.heading, s.m.vFwd });
				if (k % 20 == 0) s.whys.add(s.last.why);
			}
			if (perTick != null) perTick.run();
		}
	}

	static final Control FOLLOW = (s, others, map, budget, tick) -> {
		if (s.route == null) { s.last.set(0, 0, "planning", false); return; }
		ShipNavCommand c = s.fol.follow(s.st, others, map, budget, s.hull.cruise);
		if (c.replan) s.replans++;
		s.last.set(c.thrust, c.pivot, c.why, c.replan);
	};

	static void shipJson(Json j, Ship s, boolean withTrack) {
		j.obj();
		j.key("id").num(s.id);
		j.key("minClear").num(s.minClear);
		j.key("minSep").num(s.minSep);
		j.key("arrivedAt").num(s.arrivedAt);
		j.key("dist").num(s.dist);
		j.key("unknownHit").bool(s.unknownHit);
		j.key("replans").num(s.replans);
		j.key("planTicks").num(s.planTicks);
		j.key("x").num(s.m.x); j.key("z").num(s.m.z); j.key("heading").num(s.m.heading); j.key("speed").num(s.m.vFwd);
		if (s.route != null) {
			j.key("status").str(s.route.status.name());
			j.key("routeLen").num(s.route.length());
			j.key("expansions").num(s.route.expansions);
			j.key("goalX").num(s.route.goalX); j.key("goalZ").num(s.route.goalZ);
			j.key("routeX").nums(s.route.x); j.key("routeZ").nums(s.route.z); j.key("halfWidth").nums(s.route.halfWidth);
		}
		if (withTrack) {
			j.key("track").nums(s.track);
			j.key("whys").arr(); for (String w : s.whys) { j.sep(); j.str(w); } j.endArr();
		}
		j.end();
	}

	static void terrainJson(Json j, Terrain t, double x0, double z0, double x1, double z1, double res) {
		int w = (int) Math.ceil((x1 - x0) / res), h = (int) Math.ceil((z1 - z0) / res);
		StringBuilder sb = new StringBuilder(w * h);
		for (int jj = 0; jj < h; jj++) for (int i = 0; i < w; i++) sb.append(t.cls(x0 + (i + 0.5) * res, z0 + (jj + 0.5) * res, DRAFT));
		j.key("terrain").obj().key("x0").num(x0).key("z0").num(z0).key("res").num(res).key("w").num(w).key("h").num(h).key("cls").str(sb.toString()).end();
	}

	static void budgetJson(Json j, ShipNavBudget b, Terrain t, ShipNavMap map) {
		j.key("budget").obj().key("terrainAvg").num(b.terrainAvg()).key("terrainMax").num(b.terrainMax).key("expandAvg").num(b.expandAvg()).key("expandMax").num(b.expandMax)
			.key("ticks").num(b.ticks).key("queries").num(t.queries).key("blocks").num(map.sampledBlocks).key("transforms").num(map.transforms).end();
	}

	// ---------------------------------------------------------------- scenarios

	static Terrain archipelago() {
		return new Terrain().island(700, 600, 220).island(1500, 1400, 260).island(2300, 2100, 200).island(1000, 1900, 180)
			.island(2000, 800, 240).island(2600, 1500, 150).island(400, 1500, 160).island(1700, 2600, 200).island(900, 1200, 120).island(2200, 2650, 130);
	}

	static Terrain channel(double x0, double cz, double len, double width, double depth) {
		return new Terrain().land(x0, cz - width / 2 - depth, x0 + len, cz - width / 2).land(x0, cz + width / 2, x0 + len, cz + width / 2 + depth);
	}

	/** One ship from A to B over a terrain; terrain bounds for the plot / reference. */
	static String single(String name, Terrain t, double sx, double sz, double gx, double gz, double x0, double z0, double x1, double z1, int seconds, boolean plot, boolean reference) {
		ShipNavMap map = newMap(t);
		mutateLayer(map);
		ShipNavBudget budget = new ShipNavBudget(512, 4000);
		Ship s = new Ship(1, RADIUS, sx, sz, Math.atan2(gx - sx, gz - sz));
		mutateShip(s);
		s.goalX = gx; s.goalZ = gz;
		List<Ship> ships = new ArrayList<>();
		ships.add(s);
		s.search = ShipNavPlanner.plan(map, s.hull, sx, sz, gx, gz);
		int planTicks = planAll(ships, map, budget, 4000);
		ShipNavBudget planBudget = new ShipNavBudget(512, 4000);
		planBudget.ticks = budget.ticks; planBudget.terrainSum = budget.terrainSum; planBudget.terrainMax = budget.terrainMax; planBudget.expandSum = budget.expandSum; planBudget.expandMax = budget.expandMax;
		budget.beginTick(); budget.resetStats();
		simulate(ships, t, map, budget, seconds * 20, FOLLOW, null);
		Json j = new Json().obj();
		j.key("name").str(name);
		j.key("planTicks").num(planTicks);
		j.key("ships").arr(); j.sep(); shipJson(j, s, true); j.endArr();
		if (reference) j.key("reference").num(Reference.length(t, x0, z0, x1, z1, sx, sz, gx, gz, RADIUS, DRAFT));
		j.key("planBudget").obj().key("terrainAvg").num(planBudget.terrainAvg()).key("terrainMax").num(planBudget.terrainMax).key("expandAvg").num(planBudget.expandAvg()).key("expandMax").num(planBudget.expandMax).end();
		budgetJson(j, budget, t, map);
		if (plot) terrainJson(j, t, x0, z0, x1, z1, 16.0);
		j.end();
		return j.toString();
	}

	static String scenarioA() {
		return single("a", archipelago(), 150, 150, 2850, 2850, 0, 0, 3000, 3000, 900, true, true);
	}

	static String scenarioB() {
		Terrain t = channel(1000, 500, 800, 120, 400);
		return single("b", t, 300, 650, 2500, 400, 0, 0, 2800, 1000, 420, true, false);
	}

	static String scenarioC() {
		Terrain t = new Terrain().land(900, 600, 1700, 660).land(900, 1340, 1700, 1400).land(1640, 600, 1700, 1400);
		return single("c", t, 200, 1000, 2400, 1000, 0, 0, 2600, 2000, 500, true, false);
	}

	static String scenarioD() {
		Terrain t = new Terrain().reef(800, 500, 60, 5).reef(1300, 450, 70, 4).reef(1800, 560, 60, 6).reef(1050, 330, 50, 3).reef(1550, 640, 50, 5);
		return single("d", t, 200, 500, 2400, 500, 0, 0, 2600, 1000, 420, true, false);
	}

	static String scenarioE() {
		Terrain t = new Terrain().nan(1000, 200, 1400, 800);
		return single("e", t, 200, 500, 2400, 500, 0, 0, 2600, 1000, 420, true, false);
	}

	/** Two ships: head-on on one line, or crossing at right angles. */
	static String scenarioF(String name, boolean crossing) {
		Terrain t = new Terrain();
		ShipNavMap map = newMap(t);
		mutateLayer(map);
		ShipNavBudget budget = new ShipNavBudget(512, 4000);
		Ship a, b;
		if (!crossing) {
			a = new Ship(1, RADIUS, 0, 500, Math.PI / 2); b = new Ship(2, RADIUS, 2000, 500, -Math.PI / 2);
			a.goalX = 2000; a.goalZ = 500; b.goalX = 0; b.goalZ = 500;
		} else {
			a = new Ship(1, RADIUS, 0, 1000, Math.PI / 2); b = new Ship(2, RADIUS, 1000, 0, 0);
			a.goalX = 2000; a.goalZ = 1000; b.goalX = 1000; b.goalZ = 2000;
		}
		a.member = false; b.member = false; a.friendly = false; b.friendly = false;
		// both at cruise from the start so they meet mid-way
		a.m.vFwd = 10; a.m.lerpedThrust = 10; b.m.vFwd = 10; b.m.lerpedThrust = 10;
		mutateShip(a); mutateShip(b);
		List<Ship> ships = new ArrayList<>(); ships.add(a); ships.add(b);
		for (Ship s : ships) s.search = ShipNavPlanner.plan(map, s.hull, s.m.x, s.m.z, s.goalX, s.goalZ);
		int planTicks = planAll(ships, map, budget, 4000);
		budget.beginTick(); budget.resetStats();
		simulate(ships, t, map, budget, 300 * 20, FOLLOW, null);
		Json j = new Json().obj();
		j.key("name").str(name);
		j.key("planTicks").num(planTicks);
		j.key("ships").arr(); for (Ship s : ships) { j.sep(); shipJson(j, s, true); } j.endArr();
		budgetJson(j, budget, t, map);
		j.end();
		return j.toString();
	}

	/** Formation: flagship + 3 escorts, 3 km open water then the 120 m channel, then open water. */
	static String scenarioG() {
		Terrain t = channel(3200, 500, 800, 120, 500);
		ShipNavMap map = newMap(t);
		mutateLayer(map);
		ShipNavBudget budget = new ShipNavBudget(512, 4000);
		Ship flag = new Ship(1, RADIUS, 200, 500, Math.PI / 2);
		flag.goalX = 5000; flag.goalZ = 500;
		List<Ship> ships = new ArrayList<>();
		ships.add(flag);
		// escorts start loosely around their stations (starboard = +z when heading +x): 1 starboard, 2 port, 3 starboard rank 2
		ships.add(new Ship(2, RADIUS, 100, 600, Math.PI / 2));
		ships.add(new Ship(3, RADIUS, 100, 400, Math.PI / 2));
		ships.add(new Ship(4, RADIUS, 20, 700, Math.PI / 2));
		for (Ship s : ships) mutateShip(s);
		flag.search = ShipNavPlanner.plan(map, flag.hull, flag.m.x, flag.m.z, flag.goalX, flag.goalZ);
		int planTicks = planAll(ships, map, budget, 4000);
		budget.beginTick(); budget.resetStats();
		ShipNavFormation form = new ShipNavFormation(flag.route, 3, RADIUS, flag.hull.cruise);
		List<double[]> formLog = new ArrayList<>();
		final int[] tick = { 0 };
		final double[] escX = new double[3], escZ = new double[3];
		Control ctl = (s, others, map2, budget2, k) -> {
			if (s == flag) {
				if (flag.route == null) { s.last.set(0, 0, "planning", false); return; }
				for (int i = 0; i < 3; i++) { escX[i] = ships.get(i + 1).m.x; escZ[i] = ships.get(i + 1).m.z; }
				form.update(flag.fol.progress(), flag.m.vFwd, escX, escZ, 0.05, map2, budget2);
				ShipNavCommand c = flag.fol.follow(flag.st, others, map2, budget2, form.suggestedSpeed);
				if (c.replan) flag.replans++;
				s.last.set(c.thrust, c.pivot, c.why, c.replan);
			} else {
				int idx = (int) s.id - 1;
				ShipNavCommand c = s.fol.seek(s.st, form.slot(idx), others, map2, budget2);
				s.last.set(c.thrust, c.pivot, c.why, c.replan);
			}
		};
		Runnable per = () -> {
			tick[0]++;
			if (tick[0] % 20 == 0) {
				double[] row = new double[2 + 3 + 3 + 1];
				row[0] = tick[0] * 0.05; row[1] = form.lambda;
				for (int i = 0; i < 3; i++) row[2 + i] = form.slot(i + 1).error;
				// lateral offsets of the escorts from the flagship's route
				ShipNavProjection p = new ShipNavProjection();
				for (int i = 0; i < 3; i++) { flag.route.project(ships.get(i + 1).m.x, ships.get(i + 1).m.z, 0, flag.route.n(), p); row[5 + i] = p.lateral; }
				row[8] = flag.m.x;
				formLog.add(row);
			}
		};
		simulate(ships, t, map, budget, 760 * 20, ctl, per);
		Json j = new Json().obj();
		j.key("name").str("g");
		j.key("planTicks").num(planTicks);
		j.key("ships").arr(); for (Ship s : ships) { j.sep(); shipJson(j, s, true); } j.endArr();
		j.key("formLog").nums(formLog);
		j.key("channelX0").num(3200).key("channelX1").num(4000);
		budgetJson(j, budget, t, map);
		terrainJson(j, t, 0, 0, 5200, 1000, 16.0);
		j.end();
		return j.toString();
	}

	/** Guard: a tactical order straight at the shore, straight at a stationary ship, and a safe order. */
	static String scenarioH() {
		Json j = new Json().obj();
		j.key("name").str("h");
		// 1. shore ahead: land east of x = 1000
		{
			Terrain t = new Terrain().land(1000, -2000, 3000, 3000);
			ShipNavMap map = newMap(t); mutateLayer(map);
			ShipNavBudget budget = new ShipNavBudget(512, 4000);
			Ship s = new Ship(1, RADIUS, 300, 500, Math.PI / 2);
			mutateShip(s);
			s.m.vFwd = 10; s.m.lerpedThrust = 10;
			List<Ship> ships = new ArrayList<>(); ships.add(s);
			Control ctl = (sh, others, map2, budget2, k) -> { ShipNavCommand c = sh.fol.guard.filter(sh.st, Math.PI / 2, 10, others, map2, budget2, sh.last); };
			simulate(ships, t, map, budget, 150 * 20, ctl, null);
			j.key("shore").obj().key("minClear").num(s.minClear).key("x").num(s.m.x).key("z").num(s.m.z).key("speed").num(s.m.vFwd).key("track").nums(s.track).end();
		}
		// 2. a stationary ship 400 m dead ahead
		{
			Terrain t = new Terrain();
			ShipNavMap map = newMap(t); mutateLayer(map);
			ShipNavBudget budget = new ShipNavBudget(512, 4000);
			Ship s = new Ship(1, RADIUS, 300, 500, Math.PI / 2);
			Ship o = new Ship(2, RADIUS, 700, 500, 0);
			s.member = false; o.member = false;
			mutateShip(s); mutateShip(o);
			s.m.vFwd = 10; s.m.lerpedThrust = 10;
			List<Ship> ships = new ArrayList<>(); ships.add(s); ships.add(o);
			Control ctl = (sh, others, map2, budget2, k) -> { if (sh == s) sh.fol.guard.filter(sh.st, Math.PI / 2, 10, others, map2, budget2, sh.last); else sh.last.set(0, 0, "hold", false); };
			simulate(ships, t, map, budget, 120 * 20, ctl, null);
			j.key("ship").obj().key("minSep").num(s.minSep).key("x").num(s.m.x).key("z").num(s.m.z).key("track").nums(s.track).end();
		}
		// 3. a safe order: open water, heading 30 degrees off the current one; the guard must not deviate
		{
			Terrain t = new Terrain();
			ShipNavMap map = newMap(t); mutateLayer(map);
			ShipNavBudget budget = new ShipNavBudget(512, 4000);
			Ship s = new Ship(1, RADIUS, 300, 500, Math.PI / 2);
			mutateShip(s);
			s.m.vFwd = 10; s.m.lerpedThrust = 10;
			List<Ship> ships = new ArrayList<>(); ships.add(s);
			final double want = Math.PI / 2 + Math.toRadians(30);
			final double[] maxDelta = { 0 };
			Control ctl = (sh, others, map2, budget2, k) -> { sh.fol.guard.filter(sh.st, want, 8, others, map2, budget2, sh.last); maxDelta[0] = Math.max(maxDelta[0], Math.abs(sh.fol.guard.lastDelta)); };
			simulate(ships, t, map, budget, 60 * 20, ctl, null);
			double err = Math.toDegrees(Math.abs(ShipNavMath.wrap(s.m.heading - want)));
			j.key("safe").obj().key("maxDeltaDeg").num(Math.toDegrees(maxDelta[0])).key("headingErrDeg").num(err).key("speed").num(s.m.vFwd).end();
		}
		j.end();
		return j.toString();
	}

	/** Budget: four ships planning 6 km routes at once in a 7 km archipelago. */
	static String scenarioI() {
		Terrain t = new Terrain();
		for (int i = 0; i < 24; i++) {
			double cx = 600 + (i % 6) * 1100 + ((i / 6) % 2) * 500, cz = 700 + (i / 6) * 1500;
			t.island(cx, cz, 150 + (i * 37) % 160);
		}
		ShipNavMap map = newMap(t);
		mutateLayer(map);
		ShipNavBudget budget = new ShipNavBudget(512, 4000);
		List<Ship> ships = new ArrayList<>();
		double[][] ab = { { 200, 200, 6600, 4200 }, { 6600, 300, 300, 4300 }, { 300, 4500, 6500, 500 }, { 6700, 4600, 400, 400 } };
		for (int i = 0; i < 4; i++) {
			Ship s = new Ship(i + 1, RADIUS, ab[i][0], ab[i][1], 0);
			s.goalX = ab[i][2]; s.goalZ = ab[i][3];
			s.search = ShipNavPlanner.plan(map, s.hull, s.m.x, s.m.z, s.goalX, s.goalZ);
			ships.add(s);
		}
		int planTicks = planAll(ships, map, budget, 20000);
		Json j = new Json().obj();
		j.key("name").str("i");
		j.key("planTicks").num(planTicks);
		j.key("ships").arr(); for (Ship s : ships) { j.sep(); shipJson(j, s, false); } j.endArr();
		budgetJson(j, budget, t, map);
		j.end();
		return j.toString();
	}

	public static void main(String[] args) {
		List<String> names = new ArrayList<>();
		for (String a : args) {
			if (a.startsWith("--mutate=")) mutate = a.substring(9);
			else names.add(a);
		}
		StringBuilder out = new StringBuilder("{");
		boolean first = true;
		for (String n : names) {
			String r;
			switch (n) {
				case "a": r = scenarioA(); break;
				case "b": r = scenarioB(); break;
				case "c": r = scenarioC(); break;
				case "d": r = scenarioD(); break;
				case "e": r = scenarioE(); break;
				case "f": r = scenarioF("f", false); break;
				case "f2": r = scenarioF("f2", true); break;
				case "g": r = scenarioG(); break;
				case "h": r = scenarioH(); break;
				case "i": r = scenarioI(); break;
				default: throw new IllegalArgumentException(n);
			}
			if (!first) out.append(",\n");
			first = false;
			out.append('"').append(n).append("\":").append(r);
		}
		System.out.println(out.append("}"));
	}
}
"""


def compile_all(jc, tmp):
    (tmp / "ShipNavHarness.java").write_text(HARNESS, encoding="utf-8")
    out = tmp / "out"
    srcs = sorted(str(p) for p in NAV.glob("*.java")) + [str(SRC / "ai/ship/ShipHelmModel.java"), str(SRC / "ai/tac/TacV.java")]
    r = subprocess.run([str(jc), "--release", "17", "-encoding", "UTF-8", "-proc:none", "-Xlint:-options", "-d", str(out)] + srcs + [str(tmp / "ShipNavHarness.java")],
                       capture_output=True, text=True)
    return r.returncode == 0, out, r.stderr


def run_harness(jv, out, args):
    env = dict(os.environ)
    env.pop("JAVA_TOOL_OPTIONS", None)
    r = subprocess.run([str(jv), "-Xss16m", "-cp", str(out), "ShipNavHarness"] + args, capture_output=True, text=True, env=env, encoding="utf-8")
    if r.returncode != 0:
        return None, r.stdout, r.stderr
    return r.stdout, r.stdout, r.stderr


def clear_ok(s):
    return s["minClear"] is None or s["minClear"] >= 0.0


def fmt(v, nd=1):
    return "n/a" if v is None else ("%.*f" % (nd, v))


def scenario_checks(res):
    # a
    a = res["a"]
    s = a["ships"][0]
    ratio = s["dist"] / a["reference"] if a["reference"] and a["reference"] > 0 else None
    check(s.get("status") == "FOUND" and s["arrivedAt"] > 0 and clear_ok(s),
          f"a archipelago: route FOUND in {a['planTicks']:.0f} ticks, arrived at {fmt(s['arrivedAt'], 0)} s, hull never over water shallower than its "
          f"draft (worst clearance beyond the hull radius {fmt(s['minClear'])} m)")
    check(ratio is not None and ratio <= 1.3,
          f"a archipelago: sailed {s['dist']:.0f} m = {fmt(ratio, 3)} x the shortest navigable route ({a['reference']:.0f} m, independent 4 m grid Dijkstra) <= 1.3")
    note(f"a: plan {a['planTicks']:.0f} ticks, {s['expansions']:.0f} expansions, plan budget terrain avg {a['planBudget']['terrainAvg']:.0f} max {a['planBudget']['terrainMax']:.0f}, "
         f"expand avg {a['planBudget']['expandAvg']:.0f} max {a['planBudget']['expandMax']:.0f}; sailing terrain avg {a['budget']['terrainAvg']:.2f}/tick")
    # b
    s = res["b"]["ships"][0]
    check(s.get("status") == "FOUND" and s["arrivedAt"] > 0 and clear_ok(s),
          f"b channel 120 x 800 m: through without touching the banks (worst clearance {fmt(s['minClear'])} m), arrived at {fmt(s['arrivedAt'], 0)} s")
    # c
    s = res["c"]["ships"][0]
    inside = [p for p in s["track"] if 900 < p[1] < 1640 and 660 < p[2] < 1340]
    check(s.get("status") == "FOUND" and s["arrivedAt"] > 0 and clear_ok(s) and not inside,
          f"c U-shaped bay: planned round the arms, never entered the bay ({len(inside)} track samples inside), arrived at {fmt(s['arrivedAt'], 0)} s, "
          f"worst clearance {fmt(s['minClear'])} m")
    # d
    s = res["d"]["ships"][0]
    check(s.get("status") == "FOUND" and s["arrivedAt"] > 0 and clear_ok(s),
          f"d reefs (depth 3-6 m, draft 8): all avoided, worst clearance {fmt(s['minClear'])} m, arrived at {fmt(s['arrivedAt'], 0)} s")
    # e
    s = res["e"]["ships"][0]
    check(s.get("status") == "FOUND" and s["arrivedAt"] > 0 and clear_ok(s) and not s["unknownHit"],
          f"e unknown area (NaN 400 x 600 m): routed round it, hull never over it, arrived at {fmt(s['arrivedAt'], 0)} s")
    # f / f2
    for key, label in (("f", "f head-on on one line"), ("f2", "f crossing at right angles")):
        ships = res[key]["ships"]
        gap = min(x["minSep"] for x in ships)
        arr = [x["arrivedAt"] for x in ships]
        whys = sorted({w for x in ships for w in x["whys"] if w.startswith("ship:") or w.startswith("standon")})
        check(gap >= 20.0 and all(0 < t <= 300 for t in arr),
              f"{label}: closest hull gap {gap:.1f} m >= 20 m beyond the radii, arrived at {', '.join(fmt(t, 0) for t in arr)} s (<= 300), rules used {whys}")
    # g
    g = res["g"]
    log = g["formLog"]
    ships = g["ships"]
    exit_t = next((r[0] for r in log if r[8] > g["channelX1"]), None)
    enter_t = next((r[0] for r in log if r[8] > g["channelX0"]), None)
    fold_start = next((r[0] for r in log if r[1] < 0.999), None)
    column_by = next((r[0] for r in log if r[1] <= 0.001), None)
    open_err = [e for r in log if 60 <= r[0] < (fold_start or 1e9) for e in r[2:5]]
    med = statistics.median(open_err) if open_err else None
    chan_lat = max((max(abs(l) for l in r[5:8]) for r in log if g["channelX0"] <= r[8] <= g["channelX1"]), default=None)
    respread = next((r[0] for r in log if exit_t is not None and r[0] > exit_t and r[1] >= 0.999 and max(r[2:5]) <= 60.0), None)
    gap = min(x["minSep"] for x in ships)
    check(med is not None and med <= 60.0 and fold_start is not None and fold_start > 60,
          f"g formation: wedge held over the open water, median escort-to-station error {fmt(med)} m <= 60 (from 60 s to the fold at {fmt(fold_start, 0)} s)")
    check(column_by is not None and enter_t is not None and column_by < enter_t and chan_lat is not None and chan_lat <= 25.0,
          f"g formation: column formed at {fmt(column_by, 0)} s before the channel ({fmt(enter_t, 0)} s), escorts within {fmt(chan_lat)} m of the centreline inside it")
    check(respread is not None and exit_t is not None and respread - exit_t <= 120.0,
          f"g formation: wedge again {fmt(None if respread is None or exit_t is None else respread - exit_t, 0)} s after the flagship left the channel (<= 120)")
    check(all(clear_ok(x) for x in ships) and gap >= 0.0 and ships[0]["arrivedAt"] > 0,
          f"g formation: no grounding (worst clearance {fmt(min(x['minClear'] for x in ships))} m), no collision (closest hull gap {gap:.1f} m), flagship arrived at "
          f"{fmt(ships[0]['arrivedAt'], 0)} s")
    note(f"g: sailing terrain queries avg {g['budget']['terrainAvg']:.1f}/tick max {g['budget']['terrainMax']:.0f}, {g['budget']['blocks']:.0f} chart blocks sampled")
    # h
    h = res["h"]
    check(h["shore"]["minClear"] >= 0.0 and h["shore"]["speed"] < 0.5,
          f"h guard: ordered straight at the shore at 10 m/s, stopped {h['shore']['minClear']:.0f} m short of the shallows")
    check(h["ship"]["minSep"] >= 20.0, f"h guard: ordered straight at a stationary ship 400 m ahead, passed it with {h['ship']['minSep']:.0f} m beyond the radii")
    check(h["safe"]["maxDeltaDeg"] <= 5.0 and h["safe"]["headingErrDeg"] <= 5.0,
          f"h guard: a safe order is passed through, largest deviation {h['safe']['maxDeltaDeg']:.1f} degrees, settled {h['safe']['headingErrDeg']:.1f} degrees off the order")
    # i
    i = res["i"]
    b = i["budget"]
    check(b["terrainMax"] <= 512 and b["expandMax"] <= 4000 and all(x.get("status") == "FOUND" for x in i["ships"]),
          f"i budgets: four ships planning {min(x['routeLen'] for x in i['ships']):.0f}-{max(x['routeLen'] for x in i['ships']):.0f} m routes at once: terrain queries "
          f"avg {b['terrainAvg']:.0f} max {b['terrainMax']:.0f} (<= 512), expansions avg {b['expandAvg']:.0f} max {b['expandMax']:.0f} (<= 4000) per tick, "
          f"all found in {i['planTicks']:.0f} ticks")
    note(f"i: {b['queries']:.0f} terrain queries, {b['blocks']:.0f} blocks, {b['transforms']:.0f} distance transforms, per ship plan ticks "
         f"{[int(x['planTicks']) for x in i['ships']]}")


def determinism(jv, out):
    r1, _, e1 = run_harness(jv, out, ["a", "f", "g"])
    r2, _, e2 = run_harness(jv, out, ["a", "f", "g"])
    check(r1 is not None and r1 == r2, f"j determinism: two runs of a, f, g give byte-identical output ({0 if r1 is None else len(r1)} bytes)")


def mutations(jv, out):
    r, _, err = run_harness(jv, out, ["d", "--mutate=terrain"])
    s = json.loads(r)["d"]["ships"][0] if r else None
    check(s is not None and s["minClear"] is not None and s["minClear"] < 0.0,
          f"4.2 mutation: planning margin, terrain margin, look-ahead, chart point margin and depth margin all 0 -> d FAILS as expected "
          f"(hull {fmt(None if s is None else -s['minClear'])} m over water shallower than its draft)")
    r, _, err = run_harness(jv, out, ["f", "--mutate=ship"])
    ships = json.loads(r)["f"]["ships"] if r else None
    gap = min(x["minSep"] for x in ships) if ships else None
    check(gap is not None and gap < 20.0, f"4.2 mutation: contact look-ahead horizons and ship margins 0 -> f FAILS as expected (closest gap {fmt(gap)} m < 20)")


def strip_java(code):
    code = re.sub(r"/\*.*?\*/", "", code, flags=re.S)
    code = re.sub(r"//[^\n]*", "", code)
    code = re.sub(r'"(?:\\.|[^"\\])*"', '""', code)
    return code


def source_checks():
    files = sorted(NAV.glob("*.java"))
    check(len(files) >= 15, f"4.3 {len(files)} source files in ai/ship/nav")
    bad_import = []
    bad_lambda = []
    bad_nested = []
    for f in files:
        raw = f.read_text(encoding="utf-8")
        code = strip_java(raw)
        for imp in re.findall(r"^import\s+([\w.]+)", raw, flags=re.M):
            if imp.startswith(("net.minecraft", "net.minecraftforge", "org.valkyrienskies", "com.mojang", "com.simibubi")) or not (
                    imp.startswith("java.") or imp.startswith("com.yourname.radaraddon.ai.")):
                bad_import.append(f"{f.name}: {imp}")
        if "->" in code or "::" in code or re.search(r"new\s+[\w.<>]+\s*\([^)]*\)\s*\{", code):
            bad_lambda.append(f.name)
        body = code.split("{", 1)[1] if "{" in code else ""
        if re.search(r"^\s+(?:public\s+|private\s+|protected\s+|static\s+|final\s+|abstract\s+)*(?:class|interface|enum)\s+\w", body, flags=re.M):
            bad_nested.append(f.name)
    check(not bad_import, "4.3 no Minecraft / Forge / VS / Create imports (only java.* and the pure ai packages)" + ("" if not bad_import else f": {bad_import}"))
    check(not bad_lambda, "4.3 no lambdas, method references or anonymous classes" + ("" if not bad_lambda else f": {bad_lambda}"))
    check(not bad_nested, "4.3 top-level classes only (no nested class / interface / enum)" + ("" if not bad_nested else f": {bad_nested}"))
    depth = (NAV / "ShipDepthSource.java").read_text(encoding="utf-8")
    check("public interface ShipDepthSource" in depth and "double floorY(int x, int z);" in depth, "3.1 ShipDepthSource is the card's interface")
    cmd = (NAV / "ShipNavCommand.java").read_text(encoding="utf-8")
    check(all(k in cmd for k in ("public double thrust;", "public double pivot;", "public String why", "public boolean replan;")), "3.4 ShipNavCommand {thrust, pivot, why, replan}")


def plot(res, path):
    try:
        import matplotlib
        matplotlib.use("Agg")
        import matplotlib.pyplot as plt
        from matplotlib.colors import ListedColormap
        from matplotlib.lines import Line2D
        from matplotlib.patches import Patch
    except Exception as e:  # pragma: no cover
        check(False, f"matplotlib available for the PNG: {e}")
        return
    terrain_cmap = ListedColormap(["#cde2fb", "#fab219", "#898781", "#e1e0d9"])  # deep, shallow (< draft), land, unknown
    series = ["#2a78d6", "#eb6834", "#1baf7a", "#eda100"]
    fig = plt.figure(figsize=(14, 11), facecolor="#fcfcfb")
    gs = fig.add_gridspec(2, 2, height_ratios=[1.0, 0.42], hspace=0.22, wspace=0.12)
    axes = [fig.add_subplot(gs[0, 0]), fig.add_subplot(gs[0, 1]), fig.add_subplot(gs[1, :])]
    titles = {
        "a": "a  archipelago: route and track (%.2f x shortest)" % (res["a"]["ships"][0]["dist"] / res["a"]["reference"]),
        "c": "c  U-shaped bay: planned round the arms",
        "g": "g  flagship + 3 escorts: wedge, column through the 120 m channel, wedge again",
    }
    for ax, key in zip(axes, ("a", "c", "g")):
        sc = res[key]
        t = sc["terrain"]
        w, h, r = int(t["w"]), int(t["h"]), t["res"]
        grid = [[int(t["cls"][j * w + i]) for i in range(w)] for j in range(h)]
        ax.imshow(grid, cmap=terrain_cmap, vmin=0, vmax=3, origin="upper", extent=[t["x0"], t["x0"] + w * r, t["z0"] + h * r, t["z0"]], interpolation="nearest")
        for k, s in enumerate(sc["ships"]):
            if s.get("routeX"):
                ax.plot(s["routeX"], s["routeZ"], color="#0b0b0b", lw=1.2, ls=(0, (4, 3)), zorder=3)
            xs = [p[1] for p in s["track"]]
            zs = [p[2] for p in s["track"]]
            ax.plot(xs, zs, color=series[k % len(series)], lw=2.0, zorder=4)
            ax.plot(xs[0], zs[0], marker="o", ms=6, color=series[k % len(series)], mec="#fcfcfb", zorder=5)
        s0 = sc["ships"][0]
        ax.plot(s0["goalX"], s0["goalZ"], marker="*", ms=12, color="#0b0b0b", mec="#fcfcfb", zorder=6)
        ax.annotate("goal", (s0["goalX"], s0["goalZ"]), textcoords="offset points", xytext=(6, 6), fontsize=9, color="#52514e")
        ax.annotate("start", (s0["track"][0][1], s0["track"][0][2]), textcoords="offset points", xytext=(6, -12), fontsize=9, color="#52514e")
        ax.set_title(titles[key], fontsize=11, loc="left", color="#0b0b0b")
        ax.set_aspect("equal")
        ax.set_xlabel("x (m)", fontsize=9, color="#898781")
        ax.set_ylabel("z (m)", fontsize=9, color="#898781")
        ax.tick_params(colors="#898781", labelsize=8)
        for sp in ax.spines.values():
            sp.set_color("#c3c2b7")
        if key == "g":
            ax.axvspan(sc["channelX0"], sc["channelX1"], color="#0b0b0b", alpha=0.04, zorder=2)
            ax.annotate("channel", ((sc["channelX0"] + sc["channelX1"]) / 2, t["z0"] + 60), ha="center", fontsize=9, color="#52514e")
    handles = [Patch(facecolor="#cde2fb", label="deep water"), Patch(facecolor="#fab219", label="shallower than the draft"), Patch(facecolor="#898781", label="land"),
               Line2D([0], [0], color="#0b0b0b", ls=(0, (4, 3)), lw=1.2, label="planned route"),
               Line2D([0], [0], color=series[0], lw=2, label="ship 1 / flagship track"), Line2D([0], [0], color=series[1], lw=2, label="escort 1"),
               Line2D([0], [0], color=series[2], lw=2, label="escort 2"), Line2D([0], [0], color=series[3], lw=2, label="escort 3")]
    fig.legend(handles=handles, loc="lower center", ncol=4, fontsize=9, frameon=False, bbox_to_anchor=(0.5, 0.005))
    fig.suptitle("SH-NAV closed-loop scenarios (ShipHelmModel.xgetl hulls, 20 Hz, synthetic terrain)", fontsize=12, color="#0b0b0b", x=0.02, ha="left")
    path.parent.mkdir(parents=True, exist_ok=True)
    fig.savefig(path, dpi=110, facecolor=fig.get_facecolor(), bbox_inches="tight")
    plt.close(fig)
    check(path.exists() and path.stat().st_size > 10000, f"4.4 PNG written: {path.relative_to(ROOT)} ({path.stat().st_size // 1024 if path.exists() else 0} KiB)")


def main(argv):
    no_plot = "--no-plot" in argv
    keep = argv[argv.index("--keep") + 1] if "--keep" in argv else None
    jc, jv = javac()
    check(jc is not None, "javac and java available")
    if jc is None:
        return
    tmpdir = tempfile.mkdtemp(prefix="ship_nav_")
    try:
        tmp = Path(tmpdir)
        ok, out, err = compile_all(jc, tmp)
        check(ok, "ai/ship/nav/** + ShipHelmModel + TacV + harness compile with javac --release 17" + ("" if ok else ": " + err[-1500:]))
        if not ok:
            return
        raw, _, err = run_harness(jv, out, ["a", "b", "c", "d", "e", "f", "f2", "g", "h", "i"])
        if raw is None:
            check(False, "closed-loop harness runs: " + err[-1200:])
            return
        res = json.loads(raw)
        if keep:
            Path(keep).mkdir(parents=True, exist_ok=True)
            (Path(keep) / "ship_nav_results.json").write_text(raw, encoding="utf-8")
        scenario_checks(res)
        determinism(jv, out)
        mutations(jv, out)
        if not no_plot:
            plot(res, PNG)
    finally:
        shutil.rmtree(tmpdir, ignore_errors=True)


main(sys.argv[1:])
source_checks()
print(f"test_ship_nav: pass={PASS} fail={FAIL}")
sys.exit(1 if FAIL else 0)
