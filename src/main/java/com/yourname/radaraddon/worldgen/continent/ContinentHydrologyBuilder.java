package com.yourname.radaraddon.worldgen.continent;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** V3 additions to the frozen v2 coarse terrain: mountain headwaters and lake basins on connected drainage paths. */
final class ContinentHydrologyBuilder {
	static final int RIM_SAMPLES = 16, SAMPLES_PER_LAKE = RIM_SAMPLES + 1;
	private ContinentHydrologyBuilder() {}

	static List<ContinentLakePlan> plan(long seed, GuideMath.Grid g, boolean[] land, boolean[] river,
			int[] down, double[] elevation, double[] catchment, double[] coast, float[] erosion) {
		ArrayList<ContinentLakePlan> lakes = new ArrayList<>();
		// Follow the dominant upstream branch of each old trunk to a small headwater catchment. A river must not begin
		// abruptly as a hundred-block-wide trench at the old 10 km² threshold.
		int[] upstream = new int[g.n]; Arrays.fill(upstream, -1);
		boolean[] hasRiverChild = new boolean[g.n];
		for (int i = 0; i < g.n; i++) {
			int j = down[i]; if (!land[i] || j < 0 || !land[j]) continue;
			if (upstream[j] < 0 || catchment[i] > catchment[upstream[j]]) upstream[j] = i;
			if (river[i]) hasRiverChild[j] = true;
		}
		for (int i = 0; i < g.n; i++) if (river[i] && !hasRiverChild[i]) {
			int j = upstream[i];
			for (int n = 0; j >= 0 && catchment[j] >= 0.15 && n < g.n; n++, j = upstream[j]) river[j] = true;
		}
		GuideMath.Rng rng = new GuideMath.Rng(seed ^ 0x487964726F6C6F67L);
		// Select snowy mountain basins, then retain their entire drainage path. The old elevation cutoff is deliberately
		// not applied here: it was the reason rivers stopped at the foot of the landmark mountain range.
		for (int k = 0; k < 2; k++) {
			int best = -1; double score = -Double.MAX_VALUE;
			for (int i = 0; i < g.n; i++) {
				if (!land[i] || coast[i] < 1800 || erosion[i] > -0.42 || down[i] < 0 || catchment[i] < 0.025 || catchment[i] > 3) continue;
				if (near(lakes, g.cx(i), g.cz(i), 3800)) continue;
				double basin = surroundingLow(g, elevation, i, 360) - elevation[i];
				double s = -erosion[i] * 90 + basin * 2 + Math.min(coast[i], 6000) / 1000 + Math.min(catchment[i], 1);
				if (s > score) { best = i; score = s; }
			}
			if (best < 0) break;
			add(lakes, g, down, rng, best, true);
			// A priority-flood parent always reaches the sea. Bound the walk as a corruption guard.
			int i = best;
			for (int n = 0; i >= 0 && land[i] && n < g.n; n++, i = down[i]) river[i] = true;
		}
		// Large lowland lakes sit on real trunk routes. Their entire footprint remains well inside the continent coast.
		for (int k = 0; k < 3; k++) {
			int best = -1; double score = -Double.MAX_VALUE;
			for (int i = 0; i < g.n; i++) {
				if (!river[i] || coast[i] < 2000 || erosion[i] < 0.02 || catchment[i] < ContinentGuideBuilder.A_MIN) continue;
				if (near(lakes, g.cx(i), g.cz(i), 4000)) continue;
				double basin = surroundingLow(g, elevation, i, 800) - elevation[i];
				double s = Math.min(coast[i], 5500) / 140 + basin * 2 + Math.sqrt(catchment[i]);
				if (s > score) { best = i; score = s; }
			}
			if (best < 0) break;
			add(lakes, g, down, rng, best, false);
		}
		return lakes;
	}

	private static boolean near(List<ContinentLakePlan> lakes, double x, double z, double distance) {
		for (ContinentLakePlan l : lakes) if (Math.hypot(l.shape.x - x, l.shape.z - z) < distance) return true;
		return false;
	}

	private static double surroundingLow(GuideMath.Grid g, double[] h, int i, double radius) {
		double low = Double.MAX_VALUE;
		for (int k = 0; k < 8; k++) {
			double angle = k * Math.PI / 4;
			double x = g.cx(i) + radius * StrictMath.cos(angle), z = g.cz(i) + radius * StrictMath.sin(angle);
			low = Math.min(low, g.bilinear(h, (z - g.z0) / g.c - 0.5, (x - g.x0) / g.c - 0.5));
		}
		return low;
	}

	private static void add(List<ContinentLakePlan> lakes, GuideMath.Grid g, int[] down, GuideMath.Rng rng, int cell, boolean mountain) {
		int next = down[cell];
		double angle = next < 0 ? 0 : StrictMath.atan2(g.cz(next) - g.cz(cell), g.cx(next) - g.cx(cell));
		double rx = mountain ? rng.uniform(320, 460) : rng.uniform(780, 1080);
		double rz = mountain ? rng.uniform(280, 400) : rng.uniform(540, 760);
		ContinentLake shape = new ContinentLake(g.cx(cell), g.cz(cell), rx, rz, angle, 63,
				mountain ? rng.uniform(40, 60) : rng.uniform(42, 68), mountain ? 192 : 240,
				mountain ? rng.uniform(10, 18) : 0, rng.uniform(0, Math.PI * 2), mountain);
		lakes.add(new ContinentLakePlan(cell, shape));
	}

	static int sampleX(ContinentLakePlan plan, int sample) {
		return (int) Math.floor(sample == 0 ? plan.shape.x : plan.shape.rimX((sample - 1) * Math.PI * 2 / RIM_SAMPLES));
	}
	static int sampleZ(ContinentLakePlan plan, int sample) {
		return (int) Math.floor(sample == 0 ? plan.shape.z : plan.shape.rimZ((sample - 1) * Math.PI * 2 / RIM_SAMPLES));
	}

	static ContinentLake[] finish(ContinentGuideBuilder.Stage1 s, int[] ground, double[] levels) {
		ContinentLake[] lakes = new ContinentLake[s.lakePlans.size()];
		for (int i = 0; i < lakes.length; i++) {
			ContinentLake shape = s.lakePlans.get(i).shape;
			int base = s.rc.length + i * SAMPLES_PER_LAKE;
			double wl = Math.min(290, ground[base] - 4);
			for (int q = 1; q < SAMPLES_PER_LAKE; q++) wl = Math.min(wl, ground[base + q] - 3);
			for (int cell : s.rc) if (shape.edge(s.g.cx(cell), s.g.cz(cell)) < 0) wl = Math.min(wl, levels[cell]);
			lakes[i] = atLevel(shape, Math.max(63, Math.floor(wl)));
		}
		// Propagate any lowering through the drainage graph, then lower affected downstream lakes. This bounded pass
		// handles a cascade of lakes while keeping every incoming/outgoing river non-increasing.
		for (int pass = 0; pass <= lakes.length; pass++) {
			for (ContinentLake lake : lakes)
				for (int cell : s.rc) if (lake.edge(s.g.cx(cell), s.g.cz(cell)) < 0) levels[cell] = lake.level;
			for (int k = s.orderLen - 1; k >= 0; k--) {
				int i = s.order[k], j = s.down[i];
				if (s.riv[i] && j >= 0 && s.riv[j]) levels[j] = Math.min(levels[j], levels[i]);
			}
			boolean changed = false;
			for (int i = 0; i < lakes.length; i++) {
				ContinentLake lake = lakes[i]; double low = lake.level;
				for (int cell : s.rc) if (lake.edge(s.g.cx(cell), s.g.cz(cell)) < 0) low = Math.min(low, levels[cell]);
				if (low < lake.level) { lakes[i] = atLevel(lake, low); changed = true; }
			}
			if (!changed) break;
		}
		return lakes;
	}

	private static ContinentLake atLevel(ContinentLake l, double level) {
		return new ContinentLake(l.x, l.z, l.radiusX, l.radiusZ, l.angle, level, l.depth, l.shore, l.rim, l.phase, l.mountain);
	}

	/**
	 * Join actual river footprints to lakes, including channels whose centre line stays outside a lake. Contact is
	 * computed once while building the guide. Only a physically touching river segment is a lake inlet/outlet;
	 * nearby parallel rivers retain their independent levels. Changes propagate through real reach junctions.
	 */
	static void joinLakeLevels(ContinentLake[] lakes, float[] x, float[] z, float[] width, float[] level, int[] reaches) {
		boolean[][] contact = new boolean[lakes.length][x.length];
		for (int j = 0; j < lakes.length; j++) for (int i = 0; i < x.length; i++)
			contact[j][i] = lakes[j].intersectsWaterDisk(x[i], z[i], width[i] / 2);
		double[] target = new double[level.length], length = new double[level.length];
		for (int i = 0; i < level.length; i++) target[i] = level[i];
		for (int r = 0; r + 1 < reaches.length; r++)
			for (int i = reaches[r] + 1; i < reaches[r + 1]; i++) length[i] = Math.hypot(x[i] - x[i - 1], z[i] - z[i - 1]);
		// Keep fractional ramp heights until the last pass: rounding each 4-block sample would flatten an entire
		// river to one level. Sixteen horizontal blocks per one vertical block gives a gradual approach to the lake.
		final double slope = 1.0 / 16.0;
		for (int pass = 0; pass <= reaches.length + lakes.length + 1; pass++) {
			boolean changed = false;
			for (int j = 0; j < lakes.length; j++) {
				ContinentLake lake = lakes[j]; double low = lake.level;
				for (int i = 0; i < level.length; i++) if (contact[j][i]) low = Math.min(low, Math.floor(target[i]));
				if (low < lake.level) { lakes[j] = lake = atLevel(lake, low); changed = true; }
				for (int r = 0; r + 1 < reaches.length; r++) {
					double cap = Double.POSITIVE_INFINITY;
					for (int i = reaches[r + 1] - 1; i >= reaches[r]; i--) {
						if (contact[j][i]) cap = lake.level;
						else if (i + 1 < reaches[r + 1]) cap += length[i + 1] * slope;
						if (cap < target[i]) { target[i] = cap; changed = true; }
					}
				}
			}
			for (int r = 0; r + 1 < reaches.length; r++)
				for (int i = reaches[r] + 1; i < reaches[r + 1]; i++)
					if (target[i] > target[i - 1]) { target[i] = target[i - 1]; changed = true; }
			java.util.HashMap<Long, Double> junction = new java.util.HashMap<>();
			for (int r = 0; r + 1 < reaches.length; r++) for (int i : new int[]{reaches[r], reaches[r + 1] - 1})
				junction.merge(pointKey(x[i], z[i]), target[i], Math::min);
			for (int r = 0; r + 1 < reaches.length; r++) {
				int start = reaches[r], end = reaches[r + 1] - 1;
				double top = junction.get(pointKey(x[start], z[start])), bottom = junction.get(pointKey(x[end], z[end]));
				if (top < target[start]) { target[start] = top; changed = true; }
				if (bottom < target[end]) {
					target[end] = bottom; changed = true;
					double cap = bottom;
					for (int i = end - 1; i >= start; i--) {
						cap += length[i + 1] * slope;
						if (cap < target[i]) target[i] = cap;
					}
				}
			}
			if (!changed) break;
		}
		for (int i = 0; i < level.length; i++) level[i] = (float) Math.floor(target[i]);
	}

	private static long pointKey(float x, float z) {
		return ((long) Float.floatToIntBits(x) << 32) | (Float.floatToIntBits(z) & 0xffffffffL);
	}
}
