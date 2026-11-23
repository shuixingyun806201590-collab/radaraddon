package com.yourname.radaraddon.client.vapor;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * VAPOR-1 card §3.3 steps 3–7: {@link WingGrid} → {@link WingGeometry}. Pure algorithm, no Minecraft types; one call does the
 * whole extraction (the slicing budget is the scan's, {@link WingScan}).
 * <ol>
 * <li>Outside air: flood from the grid's padding layer through 6-neighbours. A step across a face is allowed when neither cell
 * covers half of that face or more (card: "半格以下占用的格算可通过", taken per face so a 1/16 copycat panel lets air run along
 * it but not through it — a hollow fuselage of thin panels stays closed).</li>
 * <li>Per axis, per column: maximal runs of occupied cells; a run whose occupied thickness is ≤ 1.5 blocks and whose cells just
 * before and just after are both outside air is a wing cell, with its upper surface at the run's high end. The topmost such run
 * of a column is kept. The axis with most wing cells (y counted ×1.3) is the normal; fewer than 12 → no wing.</li>
 * <li>Chord = the longer of the ship's other two extents, span = the remaining one.</li>
 * <li>Wing cells on the normal axis are grouped 8-connected in the (chord, span) plane, neighbours within one block of height,
 * separately on each side of the span middle; per side the largest group of at least 6 cells is that side's main wing.</li>
 * <li>Per span row of a main wing: its lowest and highest chord cells are the two ends; the outermost row gives the tip.</li>
 * </ol>
 */
public final class WingExtract {
	static final float MAX_THICKNESS = 1.5f;
	static final float Y_PREFERENCE = 1.3f;
	static final int MIN_WING_CELLS = 12;
	static final int MIN_PANEL_CELLS = 6;
	static final float MAX_STEP = 1f;

	private WingExtract() {}

	public static WingGeometry extract(WingGrid g) {
		return extract(g, false);
	}

	/** @param swapChord exchange chord and span (card §7: the run-time velocity showed the longer extent is the span) */
	public static WingGeometry extract(WingGrid g, boolean swapChord) {
		boolean[] outside = outsideAir(g);
		int[] count = new int[3];
		float[][] top = new float[3][];
		for (int a = 0; a < 3; a++) {
			top[a] = wingColumns(g, outside, a);
			for (float t : top[a]) if (!Float.isNaN(t)) count[a]++;
		}
		int normal = 0;
		float best = -1;
		for (int a = 0; a < 3; a++) {
			float score = count[a] * (a == 1 ? Y_PREFERENCE : 1f);
			if (score > best) { best = score; normal = a; }
		}
		int[] size = {g.nx - 2, g.ny - 2, g.nz - 2};
		if (count[normal] < MIN_WING_CELLS) return new WingGeometry(-1, -1, -1, size, count, new WingPanel[2]);
		int p = (normal + 1) % 3, q = (normal + 2) % 3;
		int chord = (size[p] >= size[q]) != swapChord ? p : q;
		return panels(g, top[normal], count, normal, chord, 0);
	}

	/**
	 * VAPOR-1b: one part of an aircraft made of several (a wing on its own VS ship, a flap contraption). The axes come from the
	 * aircraft ({@code normal}, {@code chord} as this part's axes); {@code tipward} = 0 splits at the part's own span middle as
	 * for a whole aircraft, +1 / -1 takes the whole part as one side whose tip is at the high / low span end (right / left
	 * panel). The minimum is one panel's ({@link #MIN_PANEL_CELLS}), not a whole aircraft's.
	 */
	public static WingGeometry extractPart(WingGrid g, int normal, int chord, int tipward) {
		boolean[] outside = outsideAir(g);
		int[] count = new int[3];
		float[] top = wingColumns(g, outside, normal);
		for (float t : top) if (!Float.isNaN(t)) count[normal]++;
		int[] size = {g.nx - 2, g.ny - 2, g.nz - 2};
		if (count[normal] < MIN_PANEL_CELLS || chord == normal) return new WingGeometry(-1, -1, -1, size, count, new WingPanel[2]);
		return panels(g, top, count, normal, chord, tipward);
	}

	/**
	 * VAPOR-1b review: which side a part of a multi-part aircraft is. {@code offset}: span distance of the part's centre from the
	 * main ship's centre; {@code spanLength}: the part's own extent on its span axis; {@code outward}: the tipward sign if one-sided;
	 * {@code previous}: last tick's answer (-2 = none). Centred (under 1/4 of its span length) → 0, split at its own middle; past
	 * 1/3 → one-sided; in between the previous answer holds, so a centred wing does not flip side with every attitude change.
	 */
	public static int tipward(double offset, int spanLength, int outward, int previous) {
		double off = Math.abs(offset) / Math.max(1, spanLength);
		if (off < .25) return 0;
		if (off > 1 / 3.0 || previous == -2) return outward;
		return previous == 0 ? 0 : outward;
	}

	private static WingGeometry panels(WingGrid g, float[] top, int[] count, int normal, int chord, int tipward) {
		int[] size = {g.nx - 2, g.ny - 2, g.nz - 2};
		int p = (normal + 1) % 3, q = (normal + 2) % 3;
		int span = chord == p ? q : p;
		int nc = size[chord], ns = size[span];
		// The normal axis' columns are indexed (b, d) = ((a+1)%3, (a+2)%3) in grid coordinates; re-index to ship (chord, span).
		float[] plane = new float[nc * ns];
		Arrays.fill(plane, Float.NaN);
		int db = g.dim(p), dd = g.dim(q);
		for (int b = 1; b < db - 1; b++) for (int d = 1; d < dd - 1; d++) {
			float t = top[b * dd + d];
			if (Float.isNaN(t)) continue;
			int c = (chord == p ? b : d) - 1, s = (chord == p ? d : b) - 1;
			plane[c * ns + s] = t;
		}
		WingPanel[] panels = new WingPanel[2];
		int[] label = new int[nc * ns];
		if (tipward == 0) {
			float mid = ns * .5f;
			for (int side = 0; side < 2; side++) panels[side] = mainWing(plane, label, nc, ns, side, mid, false);
		} else {
			int side = tipward > 0 ? WingPanel.RIGHT : WingPanel.LEFT;
			panels[side] = mainWing(plane, label, nc, ns, side, 0, true);
		}
		return new WingGeometry(normal, chord, span, size, count, panels);
	}

	/** Outside-air flags per grid cell (empty cells reached from the padding layer, and passable thin cells). */
	static boolean[] outsideAir(WingGrid g) {
		int n = g.size();
		boolean[] out = new boolean[n];
		int[] queue = new int[n];
		int head = 0, tail = 0;
		for (int y = 0; y < g.ny; y++) for (int z = 0; z < g.nz; z++) for (int x = 0; x < g.nx; x++) {
			if (x != 0 && y != 0 && z != 0 && x != g.nx - 1 && y != g.ny - 1 && z != g.nz - 1) continue;
			int c = g.index(x, y, z);
			out[c] = true;
			queue[tail++] = c;
		}
		int sy = g.nx * g.nz, sz = g.nx;
		while (head < tail) {
			int c = queue[head++];
			int x = c % g.nx, z = (c / g.nx) % g.nz, y = c / sy;
			for (int axis = 0; axis < 3; axis++) {
				if (g.faceCover(c, axis) >= WingGrid.BLOCK_FACE) continue;
				int stride = axis == 0 ? 1 : axis == 1 ? sy : sz;
				int at = axis == 0 ? x : axis == 1 ? y : z, dim = g.dim(axis);
				for (int dir = -1; dir <= 1; dir += 2) {
					int to = at + dir;
					if (to < 0 || to >= dim) continue;
					int nb = c + dir * stride;
					if (out[nb] || g.faceCover(nb, axis) >= WingGrid.BLOCK_FACE) continue;
					out[nb] = true;
					queue[tail++] = nb;
				}
			}
		}
		return out;
	}

	/**
	 * Wing columns along {@code a}: for each (b, d) in grid coordinates ({@code b = (a+1)%3}, {@code d = (a+2)%3}) the upper
	 * surface (ship coordinate on {@code a}) of the topmost qualifying run, or NaN. Indexed {@code b * dim(d) + d}.
	 */
	static float[] wingColumns(WingGrid g, boolean[] outside, int a) {
		int bAxis = (a + 1) % 3, dAxis = (a + 2) % 3;
		int na = g.dim(a), nb = g.dim(bAxis), nd = g.dim(dAxis);
		float[] top = new float[nb * nd];
		Arrays.fill(top, Float.NaN);
		int[] xyz = new int[3];
		for (int b = 0; b < nb; b++) for (int d = 0; d < nd; d++) {
			xyz[bAxis] = b;
			xyz[dAxis] = d;
			int i = na - 1;
			while (i >= 0) {
				xyz[a] = i;
				int c = g.index(xyz[0], xyz[1], xyz[2]);
				if (!g.occupied(c)) { i--; continue; }
				int hiEnd = i;
				float high = i + g.hi(c, a);
				while (i - 1 >= 0) {
					xyz[a] = i - 1;
					if (!g.occupied(g.index(xyz[0], xyz[1], xyz[2]))) break;
					i--;
				}
				xyz[a] = i;
				float low = i + g.lo(g.index(xyz[0], xyz[1], xyz[2]), a);
				int below = i - 1, above = hiEnd + 1;
				boolean open = isOutside(g, outside, xyz, a, below) && isOutside(g, outside, xyz, a, above); // VAPOR-MUTANT
				if (open && high - low <= MAX_THICKNESS) {
					top[b * nd + d] = high - 1; // grid → ship coordinates
					break;
				}
				i--;
			}
		}
		return top;
	}

	private static boolean isOutside(WingGrid g, boolean[] outside, int[] xyz, int a, int at) {
		if (at < 0 || at >= g.dim(a)) return true;
		int keep = xyz[a];
		xyz[a] = at;
		boolean o = outside[g.index(xyz[0], xyz[1], xyz[2])];
		xyz[a] = keep;
		return o;
	}

	/** The largest connected group of wing cells on one side of the span middle, as a panel; null when below the minimum. */
	static WingPanel mainWing(float[] plane, int[] label, int nc, int ns, int side, float mid, boolean whole) {
		Arrays.fill(label, 0);
		int[] queue = new int[nc * ns];
		int bestLabel = 0, bestArea = 0, next = 0;
		for (int start = 0; start < plane.length; start++) {
			if (label[start] != 0 || !onSide(plane, start, ns, side, mid, whole)) continue;
			int id = ++next, head = 0, tail = 0;
			label[start] = id;
			queue[tail++] = start;
			while (head < tail) {
				int cell = queue[head++];
				int c = cell / ns, s = cell % ns;
				for (int dc = -1; dc <= 1; dc++) for (int ds = -1; ds <= 1; ds++) {
					if (dc == 0 && ds == 0) continue;
					int c2 = c + dc, s2 = s + ds;
					if (c2 < 0 || c2 >= nc || s2 < 0 || s2 >= ns) continue;
					int nb = c2 * ns + s2;
					if (label[nb] != 0 || !onSide(plane, nb, ns, side, mid, whole)) continue;
					if (Math.abs(plane[nb] - plane[cell]) > MAX_STEP) continue;
					label[nb] = id;
					queue[tail++] = nb;
				}
			}
			if (tail > bestArea) { bestArea = tail; bestLabel = id; }
		}
		if (bestArea < MIN_PANEL_CELLS) return null;
		int[] cells = new int[bestArea * 2];
		float[] tops = new float[bestArea];
		int k = 0;
		int[] cMin = new int[ns], cMax = new int[ns];
		Arrays.fill(cMin, Integer.MAX_VALUE);
		Arrays.fill(cMax, Integer.MIN_VALUE);
		for (int cell = 0; cell < plane.length; cell++) {
			if (label[cell] != bestLabel) continue;
			int c = cell / ns, s = cell % ns;
			cells[k * 2] = c;
			cells[k * 2 + 1] = s;
			tops[k++] = plane[cell];
			cMin[s] = Math.min(cMin[s], c);
			cMax[s] = Math.max(cMax[s], c);
		}
		List<WingStrip> strips = new ArrayList<>();
		// Root to tip: the left side's tip is at low span, the right side's at high span.
		for (int i = 0; i < ns; i++) {
			int s = side == WingPanel.RIGHT ? i : ns - 1 - i;
			if (cMin[s] == Integer.MAX_VALUE) continue;
			strips.add(new WingStrip(s + .5f, cMin[s], cMax[s] + 1, plane[cMin[s] * ns + s] , plane[cMax[s] * ns + s]));
		}
		WingStrip outer = strips.get(strips.size() - 1);
		float edge = side == WingPanel.RIGHT ? outer.span + .5f : outer.span - .5f;
		WingTip tip = new WingTip(edge, outer.chordMin, outer.chordMax, Math.max(outer.topAtMin, outer.topAtMax));
		return new WingPanel(side, strips.toArray(new WingStrip[0]), tip, cells, tops);
	}

	private static boolean onSide(float[] plane, int cell, int ns, int side, float mid, boolean whole) {
		if (Float.isNaN(plane[cell])) return false;
		if (whole) return true;
		float centre = cell % ns + .5f;
		return side == WingPanel.LEFT ? centre < mid : centre > mid;
	}
}
