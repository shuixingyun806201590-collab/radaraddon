package com.yourname.radaraddon.airc;

import java.util.ArrayList;
import java.util.Arrays;

/**
 * AIRC: cuts a hull bitmap into exterior, interior units, openings and envelope boxes; a resumable job ({@link #step}) so a big hull is
 * done over many ticks.
 * <p>
 * Exterior: a cubic probe ({@link #PROBE_RADIUS}: 5x5x5) starts on the outermost layer of the grid and floods twice, once never moving
 * down (where the sea can come in and drain out on a level hull), once never moving up (where the air can leave); the probe positions
 * both floods reach, grown back by the probe's radius, are the exterior. An opening under five cells wide stops the probe, so a room
 * with an open door or a shell hole stays interior with the hole as an opening (its flow is throttled, and it still keeps the sea
 * out when the hull heels the hole clear); an open-topped tub (reached only downwards) and an upturned cup (only upwards) stay interior
 * too. Small interior pockets with at least as many open faces as cells (decorative grooves) are given to the exterior. Calling a cell
 * interior is always physically valid (the flow solver lets it fill and drain); the exterior only saves work.
 * <p>
 * Units: the interior cells merged greedily into boxes (x, then z, then y; ascending y, z, x), deterministic. Openings: per unit face,
 * the cells facing another unit or the exterior, merged into rectangles. Envelope: solid and interior cells merged into boxes the same
 * way. Top-level; no state outside the instance.
 */
public final class AircSegmenter {
	public static final int NOOK_MAX = 32;
	/** The probe is a cube of 2 * PROBE_RADIUS + 1 cells: an opening narrower than that stays an opening. */
	public static final int PROBE_RADIUS = 2;
	/**
	 * A box is at most MAX_RUN cells long in x, MAX_SLAB cells a layer and MAX_BOX cells in all, so no single step of the job is long (a
	 * bigger room is several boxes in one pool).
	 */
	public static final int MAX_RUN = 64, MAX_SLAB = 2048, MAX_BOX = 8192;
	private static final short SOLID = 1, T1 = 2, T2 = 4, C3 = 8, UP = 16, DOWN = 32, EXT = 64, SEEN = 128, ENV = 256;
	private static final int UNASSIGNED = -3;

	private static final int P_INIT = 0, P_LINE_X = 1, P_LINE_Z = 2, P_LINE_Y = 3, P_SEED_UP = 4, P_FLOOD_UP = 5, P_SEED_DOWN = 6, P_FLOOD_DOWN = 7,
			P_GROW_X = 8, P_GROW_Z = 9, P_GROW_Y = 10, P_NOOKS = 11, P_UNITS = 12, P_ENVELOPE = 13, P_PORTALS = 14, P_DONE = 15;

	private final AircGrid grid;
	private final int nx, ny, nz, layer, n;
	private final short[] flag;
	private final int[] cell;
	private final int[] queue;
	private int phase, pos, head, tail, compStart, compFaces, round, cellPos;
	private boolean inComponent, cellsReady;
	private final ArrayList<AircBox> units = new ArrayList<>();
	private final ArrayList<AircBox> envelope = new ArrayList<>();
	private final ArrayList<AircPortal> portals = new ArrayList<>();
	private int[] face = new int[64];
	private int solidCells, interiorCells;
	private AircTopology result;
	private long work;

	public AircSegmenter(AircGrid grid) {
		this.grid = grid;
		this.nx = grid.nx;
		this.ny = grid.ny;
		this.nz = grid.nz;
		this.layer = nx * nz;
		this.n = grid.cells();
		this.flag = new short[n];
		this.cell = new int[n];
		this.queue = new int[n];
	}

	/** All of it at once. */
	public static AircTopology run(AircGrid grid) {
		AircSegmenter s = new AircSegmenter(grid);
		while (!s.step(Long.MAX_VALUE)) {
			// one call finishes it
		}
		return s.result();
	}

	public boolean done() {
		return phase == P_DONE;
	}

	public AircTopology result() {
		if (phase != P_DONE) throw new IllegalStateException("segmenter not done");
		return result;
	}

	/** The stage the job is in, 0 (start) .. 15 (done): for progress displays and the benchmarks. */
	public int phase() {
		return phase;
	}

	/** Cells of work done so far (for the budget reports). */
	public long work() {
		return work;
	}

	/**
	 * Does about {@code budget} cells of work (a little over: a box or a flood step is not cut in the middle); true when finished.
	 */
	public boolean step(long budget) {
		long left = Math.max(1, budget);
		while (left > 0 && phase != P_DONE) {
			long before = left;
			switch (phase) {
				case P_INIT -> left = init(left);
				case P_LINE_X -> left = lineX(left);
				case P_LINE_Z -> left = lineZ(left);
				case P_LINE_Y -> left = lineY(left);
				case P_SEED_UP -> left = seed(left, UP);
				case P_FLOOD_UP -> left = flood(left, UP);
				case P_SEED_DOWN -> left = seed(left, DOWN);
				case P_FLOOD_DOWN -> left = flood(left, DOWN);
				case P_GROW_X -> left = growX(left);
				case P_GROW_Z -> left = growZ(left);
				case P_GROW_Y -> left = growY(left);
				case P_NOOKS -> left = nooks(left);
				case P_UNITS -> left = boxUnits(left);
				case P_ENVELOPE -> left = boxEnvelope(left);
				case P_PORTALS -> left = extractPortals(left);
				default -> throw new IllegalStateException("phase " + phase);
			}
			work += before - left;
		}
		return phase == P_DONE;
	}

	private void next() {
		phase++;
		pos = 0;
		head = tail = 0;
	}

	// --- the probe: FREE = every cell within PROBE_RADIUS (a cube) is free; outside the grid counts as free. A cube erodes in
	// rounds of one cell, each round three line passes ---

	// The line passes work a row (one y, z; all x) at a time; pos counts rows.

	private long init(long left) {
		int row = pos, rows = ny * nz;
		for (; row < rows && left > 0; row++, left -= nx) {
			int base = row * nx;
			for (int i = base; i < base + nx; i++) {
				if (grid.solidAt(i)) {
					flag[i] = SOLID;
					solidCells++;
				} else {
					flag[i] = C3;
				}
			}
		}
		pos = row;
		if (row == rows) next();
		return left;
	}

	private long lineX(long left) {
		int row = pos, rows = ny * nz;
		for (; row < rows && left > 0; row++, left -= nx) {
			int base = row * nx, last = base + nx - 1;
			for (int i = base; i <= last; i++) {
				boolean c = (flag[i] & C3) != 0 && (i == base || (flag[i - 1] & C3) != 0) && (i == last || (flag[i + 1] & C3) != 0);
				if (c) flag[i] |= T1;
				else flag[i] &= ~T1;
			}
		}
		pos = row;
		if (row == rows) next();
		return left;
	}

	private long lineZ(long left) {
		int row = pos, rows = ny * nz;
		for (; row < rows && left > 0; row++, left -= nx) {
			int base = row * nx, z = row % nz;
			boolean lo = z > 0, hi = z < nz - 1;
			for (int i = base; i < base + nx; i++) {
				boolean c = (flag[i] & T1) != 0 && (!lo || (flag[i - nx] & T1) != 0) && (!hi || (flag[i + nx] & T1) != 0);
				if (c) flag[i] |= T2;
				else flag[i] &= ~T2;
			}
		}
		pos = row;
		if (row == rows) next();
		return left;
	}

	private long lineY(long left) {
		int row = pos, rows = ny * nz;
		for (; row < rows && left > 0; row++, left -= nx) {
			int base = row * nx, y = row / nz;
			boolean lo = y > 0, hi = y < ny - 1;
			for (int i = base; i < base + nx; i++) {
				boolean c = (flag[i] & T2) != 0 && (!lo || (flag[i - layer] & T2) != 0) && (!hi || (flag[i + layer] & T2) != 0);
				// in place: this pass reads T2 only
				if (c) flag[i] |= C3;
				else flag[i] &= ~C3;
			}
		}
		pos = row;
		if (row == rows) {
			if (++round < PROBE_RADIUS) {
				phase = P_LINE_X;
				pos = 0;
			} else {
				round = 0;
				next();
			}
		}
		return left;
	}

	/** The flood's seeds: the probe positions on the outermost layer of the grid. */
	private long seed(long left, short bit) {
		int row = pos, rows = ny * nz;
		for (; row < rows && left > 0; row++, left -= nx) {
			int base = row * nx, z = row % nz, y = row / nz;
			boolean whole = z == 0 || z == nz - 1 || y == 0 || y == ny - 1;
			for (int i = base; i < base + nx; i += whole ? 1 : Math.max(1, nx - 1)) {
				if ((flag[i] & C3) != 0) {
					flag[i] |= bit;
					queue[tail++] = i;
				}
			}
		}
		pos = row;
		if (row == rows) phase++;
		return left;
	}

	/** The probe's flood: sideways always, and up only (bit UP) or down only (bit DOWN). */
	private long flood(long left, short bit) {
		while (head < tail && left > 0) {
			int i = queue[head++];
			left--;
			int x = i % nx, t = i / nx, z = t % nz, y = t / nz;
			if (x > 0) visit(i - 1, bit);
			if (x < nx - 1) visit(i + 1, bit);
			if (z > 0) visit(i - nx, bit);
			if (z < nz - 1) visit(i + nx, bit);
			if (bit == UP) {
				if (y < ny - 1) visit(i + layer, bit);
			} else if (y > 0) {
				visit(i - layer, bit);
			}
		}
		if (head == tail) next();
		return left;
	}

	private void visit(int j, short bit) {
		short f = flag[j];
		if ((f & C3) != 0 && (f & bit) == 0) {
			flag[j] = (short) (f | bit);
			queue[tail++] = j;
		}
	}

	// --- the exterior = the probe positions both floods reached, grown back by the probe's radius (rounds of one cell) ---

	private long growX(long left) {
		int row = pos, rows = ny * nz;
		final int both = UP | DOWN;
		for (; row < rows && left > 0; row++, left -= nx) {
			int base = row * nx, last = base + nx - 1;
			for (int i = base; i <= last; i++) {
				boolean c;
				if (round == 0) c = (flag[i] & both) == both || (i > base && (flag[i - 1] & both) == both) || (i < last && (flag[i + 1] & both) == both);
				else c = (flag[i] & EXT) != 0 || (i > base && (flag[i - 1] & EXT) != 0) || (i < last && (flag[i + 1] & EXT) != 0);
				if (c) flag[i] |= T1;
				else flag[i] &= ~T1;
			}
		}
		pos = row;
		if (row == rows) next();
		return left;
	}

	private long growZ(long left) {
		int row = pos, rows = ny * nz;
		for (; row < rows && left > 0; row++, left -= nx) {
			int base = row * nx, z = row % nz;
			boolean lo = z > 0, hi = z < nz - 1;
			for (int i = base; i < base + nx; i++) {
				boolean c = (flag[i] & T1) != 0 || (lo && (flag[i - nx] & T1) != 0) || (hi && (flag[i + nx] & T1) != 0);
				if (c) flag[i] |= T2;
				else flag[i] &= ~T2;
			}
		}
		pos = row;
		if (row == rows) next();
		return left;
	}

	private long growY(long left) {
		int row = pos, rows = ny * nz;
		for (; row < rows && left > 0; row++, left -= nx) {
			int base = row * nx, y = row / nz;
			boolean lo = y > 0, hi = y < ny - 1;
			for (int i = base; i < base + nx; i++) {
				boolean c = (flag[i] & T2) != 0 || (lo && (flag[i - layer] & T2) != 0) || (hi && (flag[i + layer] & T2) != 0);
				// a probe position has no solid cell within its radius, so the set grown back by the radius never covers a solid cell
				if (c) flag[i] |= EXT;
			}
		}
		pos = row;
		if (row == rows) {
			if (++round < PROBE_RADIUS) {
				phase = P_GROW_X;
				pos = 0;
			} else {
				round = 0;
				next();
			}
		}
		return left;
	}

	// --- small open pockets go to the exterior ---

	private long nooks(long left) {
		while (left > 0) {
			if (!inComponent) {
				int i = pos;
				long stop = left >= n ? n : Math.min((long) n, i + left * 4);
				while (i < stop && (flag[i] & (SOLID | EXT | SEEN)) != 0) i++;
				left -= Math.min(left, (i - pos) / 4 + 1);
				pos = i;
				if (i == n) {
					next();
					return left;
				}
				if ((flag[i] & (SOLID | EXT | SEEN)) != 0) return left;
				inComponent = true;
				compStart = tail = head = 0;
				compFaces = 0;
				flag[i] |= SEEN;
				queue[tail++] = i;
			}
			while (head < tail && left > 0) {
				int i = queue[head++];
				left--;
				int x = i % nx, t = i / nx, z = t % nz, y = t / nz;
				nook(x > 0 ? i - 1 : -1);
				nook(x < nx - 1 ? i + 1 : -1);
				nook(z > 0 ? i - nx : -1);
				nook(z < nz - 1 ? i + nx : -1);
				nook(y > 0 ? i - layer : -1);
				nook(y < ny - 1 ? i + layer : -1);
			}
			if (head == tail) {
				if (tail - compStart <= NOOK_MAX && compFaces >= tail - compStart) {
					for (int q = compStart; q < tail; q++) flag[queue[q]] |= EXT;
				}
				inComponent = false;
			}
		}
		return left;
	}

	private void nook(int j) {
		if (j < 0) {
			compFaces++;
			return;
		}
		short f = flag[j];
		if ((f & SOLID) != 0) return;
		if ((f & EXT) != 0) {
			compFaces++;
			return;
		}
		if ((f & SEEN) == 0) {
			flag[j] = (short) (f | SEEN);
			queue[tail++] = j;
		}
	}

	// --- greedy boxes ---

	private long boxUnits(long left) {
		if (!cellsReady) {
			int c = cellPos;
			for (; c < n && left > 0; c++, left--) {
				short f = flag[c];
				if ((f & SOLID) != 0) cell[c] = AircTopology.CELL_SOLID;
				else if ((f & EXT) != 0) cell[c] = AircTopology.CELL_EXTERIOR;
				else {
					cell[c] = UNASSIGNED;
					interiorCells++;
				}
			}
			cellPos = c;
			if (c < n) return left;
			cellsReady = true;
		}
		int i = pos;
		while (i < n && left > 0) {
			if (cell[i] != UNASSIGNED) {
				i++;
				left--;
				continue;
			}
			int x = i % nx, t = i / nx, z = t % nz, y = t / nz;
			int x1 = x + 1;
			while (x1 < nx && x1 - x < MAX_RUN && cell[i + (x1 - x)] == UNASSIGNED) x1++;
			int z1 = z + 1;
			grow: while (z1 < nz && (x1 - x) * (z1 - z + 1) <= MAX_SLAB) {
				int row = i + (z1 - z) * nx;
				for (int k = 0; k < x1 - x; k++) if (cell[row + k] != UNASSIGNED) break grow;
				z1++;
			}
			int y1 = y + 1;
			grow: while (y1 < ny && (x1 - x) * (z1 - z) * (y1 - y + 1) <= MAX_BOX) {
				for (int zz = z; zz < z1; zz++) {
					int row = x + nx * (zz + nz * y1);
					for (int k = 0; k < x1 - x; k++) if (cell[row + k] != UNASSIGNED) break grow;
				}
				y1++;
			}
			int id = units.size();
			units.add(new AircBox(x, y, z, x1, y1, z1));
			for (int yy = y; yy < y1; yy++) {
				for (int zz = z; zz < z1; zz++) {
					int row = x + nx * (zz + nz * yy);
					Arrays.fill(cell, row, row + (x1 - x), id);
				}
			}
			left -= (long) (x1 - x) * (z1 - z) * (y1 - y);
			i += x1 - x;
		}
		pos = i;
		if (i >= n) next();
		return left;
	}

	private long boxEnvelope(long left) {
		int i = pos;
		while (i < n && left > 0) {
			if (!envTarget(i)) {
				i++;
				left--;
				continue;
			}
			int x = i % nx, t = i / nx, z = t % nz, y = t / nz;
			int x1 = x + 1;
			while (x1 < nx && x1 - x < MAX_RUN && envTarget(i + (x1 - x))) x1++;
			int z1 = z + 1;
			grow: while (z1 < nz && (x1 - x) * (z1 - z + 1) <= MAX_SLAB) {
				int row = i + (z1 - z) * nx;
				for (int k = 0; k < x1 - x; k++) if (!envTarget(row + k)) break grow;
				z1++;
			}
			int y1 = y + 1;
			grow: while (y1 < ny && (x1 - x) * (z1 - z) * (y1 - y + 1) <= MAX_BOX) {
				for (int zz = z; zz < z1; zz++) {
					int row = x + nx * (zz + nz * y1);
					for (int k = 0; k < x1 - x; k++) if (!envTarget(row + k)) break grow;
				}
				y1++;
			}
			envelope.add(new AircBox(x, y, z, x1, y1, z1));
			for (int yy = y; yy < y1; yy++) {
				for (int zz = z; zz < z1; zz++) {
					int row = x + nx * (zz + nz * yy);
					for (int k = 0; k < x1 - x; k++) flag[row + k] |= ENV;
				}
			}
			left -= (long) (x1 - x) * (z1 - z) * (y1 - y);
			i += x1 - x;
		}
		pos = i;
		if (i >= n) next();
		return left;
	}

	private boolean envTarget(int i) {
		return (flag[i] & (EXT | ENV)) == 0;
	}

	// --- openings ---

	private long extractPortals(long left) {
		while (pos < units.size() && left > 0) {
			AircBox b = units.get(pos);
			for (int axis = 0; axis < 3; axis++) {
				left -= facePortals(pos, b, axis, false);
				left -= facePortals(pos, b, axis, true);
			}
			pos++;
		}
		if (pos >= units.size()) finish();
		return left;
	}

	/**
	 * The openings on one face of a unit. On the positive face all of them (to another unit and to the exterior); on the negative face
	 * only those to the exterior, as the unit on the other side lists the shared one from its positive face.
	 */
	private int facePortals(int id, AircBox b, int axis, boolean positive) {
		int ua0, ua1, va0, va1, plane, outside;
		if (axis == 0) {
			ua0 = b.y0;
			ua1 = b.y1;
			va0 = b.z0;
			va1 = b.z1;
			plane = positive ? b.x1 : b.x0;
			outside = positive ? b.x1 : b.x0 - 1;
		} else if (axis == 1) {
			ua0 = b.x0;
			ua1 = b.x1;
			va0 = b.z0;
			va1 = b.z1;
			plane = positive ? b.y1 : b.y0;
			outside = positive ? b.y1 : b.y0 - 1;
		} else {
			ua0 = b.x0;
			ua1 = b.x1;
			va0 = b.y0;
			va1 = b.y1;
			plane = positive ? b.z1 : b.z0;
			outside = positive ? b.z1 : b.z0 - 1;
		}
		int du = ua1 - ua0, dv = va1 - va0;
		if (face.length < du * dv) face = new int[du * dv];
		final int none = AircTopology.CELL_SOLID, used = Integer.MIN_VALUE;
		for (int v = 0; v < dv; v++) {
			for (int u = 0; u < du; u++) {
				int x, y, z;
				if (axis == 0) {
					x = outside;
					y = ua0 + u;
					z = va0 + v;
				} else if (axis == 1) {
					x = ua0 + u;
					y = outside;
					z = va0 + v;
				} else {
					x = ua0 + u;
					y = va0 + v;
					z = outside;
				}
				int other = grid.inside(x, y, z) ? cell[grid.index(x, y, z)] : AircTopology.CELL_EXTERIOR;
				if (!positive && other >= 0) other = none;
				face[u + du * v] = other;
			}
		}
		for (int v = 0; v < dv; v++) {
			for (int u = 0; u < du; u++) {
				int other = face[u + du * v];
				if (other == none || other == used) continue;
				int u1 = u + 1;
				while (u1 < du && face[u1 + du * v] == other) u1++;
				int v1 = v + 1;
				grow: while (v1 < dv) {
					for (int k = u; k < u1; k++) if (face[k + du * v1] != other) break grow;
					v1++;
				}
				for (int vv = v; vv < v1; vv++) Arrays.fill(face, u + du * vv, u1 + du * vv, used);
				int oth = other == AircTopology.CELL_EXTERIOR ? AircPortal.EXTERIOR : other;
				portals.add(positive ? new AircPortal(axis, plane, ua0 + u, va0 + v, ua0 + u1, va0 + v1, id, oth)
						: new AircPortal(axis, plane, ua0 + u, va0 + v, ua0 + u1, va0 + v1, oth, id));
			}
		}
		return du * dv;
	}

	private void finish() {
		result = new AircTopology(grid, units.toArray(new AircBox[0]), portals.toArray(new AircPortal[0]), envelope.toArray(new AircBox[0]), cell,
				solidCells, interiorCells);
		phase = P_DONE;
	}
}
