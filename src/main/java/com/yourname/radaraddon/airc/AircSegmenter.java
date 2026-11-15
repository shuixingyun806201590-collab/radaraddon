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
 * Rooms (pools): the interior is cut at its throats, the places where the space narrows between two wider ones (see the rooms
 * section); a pool has one water level and one air space. Units: the cells of each room merged greedily into boxes (x, then z, then
 * y; ascending y, z, x), deterministic. Openings: per unit face, the cells facing another unit or the exterior, merged into
 * rectangles. Envelope: solid and interior cells merged into boxes the same way. Top-level; no state outside the instance.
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
	/** A passage is a throat only up to this cross-section (cells); a wider gap between two spaces makes them one room. */
	public static final int THROAT_MAX = 64;
	/** The largest grid the job takes (14 bytes a cell while it runs). */
	public static final int MAX_CELLS = 1 << 24;
	private static final short SOLID = 1, T1 = 2, T2 = 4, C3 = 8, UP = 16, DOWN = 32, EXT = 64, SEEN = 128, ENV = 256, THROAT = 512, BLOB = 1024;
	private static final int UNASSIGNED = -3;

	private static final int P_INIT = 0, P_LINE_X = 1, P_LINE_Z = 2, P_LINE_Y = 3, P_SEED_UP = 4, P_FLOOD_UP = 5, P_SEED_DOWN = 6, P_FLOOD_DOWN = 7,
			P_GROW_X = 8, P_GROW_Z = 9, P_GROW_Y = 10, P_NOOKS = 11, P_CELLS = 12, P_THROATS = 13, P_ROOMS = 14, P_BLOBS = 15, P_UNITS = 16,
			P_ENVELOPE = 17, P_PORTALS = 18, P_DONE = 19;
	private static final int NEAR = 4;

	private final AircGrid grid;
	private final int nx, ny, nz, layer, n;
	private final short[] flag;
	private final int[] cell;
	private final int[] queue;
	/** The room (pool) of each interior cell. */
	private final int[] room;
	/** The patches of the cross-sections of one axis at a time (see throats). */
	private int[] parent = new int[1024], area = new int[1024], openMinus = new int[1024], openPlus = new int[1024], near = new int[1024 * 2 * NEAR];
	private boolean[] seaMinus = new boolean[1024], seaPlus = new boolean[1024], throat = new boolean[0], lastThroat = new boolean[0];
	private int patches, axisStep, stage;
	private int rooms, blobBest;
	private int[] roomVolume = new int[64];
	private final ArrayList<Integer> unitRoom = new ArrayList<>();
	private int phase, pos, head, tail, compStart, compFaces, round;
	private boolean inComponent;
	private final ArrayList<AircBox> units = new ArrayList<>();
	private final ArrayList<AircBox> envelope = new ArrayList<>();
	private final ArrayList<AircPortal> portals = new ArrayList<>();
	private int[] face = new int[64];
	private int solidCells, interiorCells;
	private AircTopology result;
	private long work;

	public AircSegmenter(AircGrid grid) {
		if (grid.cells() > MAX_CELLS) throw new IllegalArgumentException("hull grid of " + grid.cells() + " cells is over " + MAX_CELLS);
		// the job reads the bitmap over many steps: its own copy, so the caller may go on changing its grid
		grid = grid.copy();
		this.grid = grid;
		this.nx = grid.nx;
		this.ny = grid.ny;
		this.nz = grid.nz;
		this.layer = nx * nz;
		this.n = grid.cells();
		this.flag = new short[n];
		this.cell = new int[n];
		this.queue = new int[n];
		this.room = new int[n];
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

	/** The stage the job is in, 0 (start) .. 19 (done): for progress displays and the benchmarks. */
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
				case P_CELLS -> left = cells(left);
				case P_THROATS -> left = throats(left);
				case P_ROOMS -> left = rooms(left);
				case P_BLOBS -> left = blobs(left);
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

	// --- rooms: the interior cut at its throats ---
	// A throat is a small cross-section of the space (a patch of at most THROAT_MAX cells in a plane across an axis) with the space
	// opening on both sides of it: a doorway, a hatch, a shell hole, a passage between two rooms. The interior without its throat
	// cells falls into rooms; each connected group of throat cells then joins the largest room it touches, so the one opening left on
	// its other side is the orifice between the two rooms.

	private long cells(long left) {
		int c = pos;
		for (; c < n && left > 0; c++, left--) {
			short f = flag[c];
			room[c] = -1;
			if ((f & SOLID) != 0) cell[c] = AircTopology.CELL_SOLID;
			else if ((f & EXT) != 0) cell[c] = AircTopology.CELL_EXTERIOR;
			else {
				cell[c] = UNASSIGNED;
				interiorCells++;
			}
		}
		pos = c;
		if (c == n) next();
		return left;
	}

	// The cross-sections: for an axis, every plane across it is cut into its connected patches of interior cells. A patch knows its
	// area, how much of it touches interior cells and the exterior on either side, and which patches those are (up to a few). All
	// passes run through the cells in memory order.

	private int find(int r) {
		while (parent[r] != r) {
			parent[r] = parent[parent[r]];
			r = parent[r];
		}
		return r;
	}

	private void patchArrays(int need) {
		if (parent.length >= need) return;
		int cap = Math.max(need, parent.length * 2);
		parent = Arrays.copyOf(parent, cap);
		area = Arrays.copyOf(area, cap);
		openMinus = Arrays.copyOf(openMinus, cap);
		openPlus = Arrays.copyOf(openPlus, cap);
		seaMinus = Arrays.copyOf(seaMinus, cap);
		seaPlus = Arrays.copyOf(seaPlus, cap);
		near = Arrays.copyOf(near, cap * 2 * NEAR);
	}

	/** The three axes in turn: label the planes of one (marking the throats found for the axis before), sum up, decide; then mark the last. */
	private long throats(long left) {
		while (left > 0 && axisStep <= 3) {
			if (axisStep == 3) {
				left = mark(left);
			} else {
				int axis = axisStep == 0 ? 0 : axisStep == 1 ? 2 : 1;
				if (stage == 0) left = label(left, axis);
				else if (stage == 1) left = contacts(left, axis);
				else left = decide(left);
			}
		}
		if (axisStep > 3) next();
		return left;
	}

	/**
	 * queue[c] = a patch id for interior cell c: that of the cell before it in its plane (along the first of the two in-plane axes),
	 * else a new one; joined with the patch of the cell before it along the second. An interior cell is never on the grid's edge (the
	 * padding is exterior). The cell still holds its patch of the axis before when it is visited: a throat found there is marked now.
	 */
	private long label(long left, int axis) {
		// the two in-plane steps back
		int s1 = axis == 0 ? nx : 1, s2 = axis == 1 ? nx : layer;
		if (pos == 0) patches = 0;
		boolean markLast = axisStep > 0;
		int c = pos;
		for (; c < n && left > 0; c++, left--) {
			if (cell[c] != UNASSIGNED) continue;
			if (markLast && lastThroat[queue[c]]) flag[c] |= THROAT;
			int r;
			if (cell[c - s1] == UNASSIGNED) {
				r = queue[c - s1];
			} else {
				r = patches++;
				patchArrays(patches);
				parent[r] = r;
				area[r] = 0;
				openMinus[r] = openPlus[r] = 0;
				seaMinus[r] = seaPlus[r] = false;
				Arrays.fill(near, r * 2 * NEAR, (r + 1) * 2 * NEAR, -1);
			}
			queue[c] = r;
			if (cell[c - s2] == UNASSIGNED) {
				int ra = find(r), rb = find(queue[c - s2]);
				if (ra != rb) parent[rb] = ra;
			}
		}
		pos = c;
		if (c == n) {
			stage = 1;
			pos = 0;
		}
		return left;
	}

	/** Every cell to its patch's root; the areas; what each patch touches in the plane before it and in the exterior either side. */
	private long contacts(long left, int axis) {
		int sa = axis == 0 ? 1 : axis == 1 ? layer : nx;
		int c = pos;
		for (; c < n && left > 0; c++, left--) {
			if (cell[c] != UNASSIGNED) continue;
			int r = find(queue[c]);
			queue[c] = r;
			area[r]++;
			int lower = cell[c - sa];
			if (lower == AircTopology.CELL_EXTERIOR) seaMinus[r] = true;
			else if (lower == UNASSIGNED) {
				int o = queue[c - sa];
				openMinus[r]++;
				openPlus[o]++;
				nearAdd(o, 1, r);
				nearAdd(r, 0, o);
			}
			if (cell[c + sa] == AircTopology.CELL_EXTERIOR) seaPlus[r] = true;
		}
		pos = c;
		if (c == n) {
			if (throat.length < patches) throat = new boolean[Math.max(patches, throat.length * 2)];
			stage = 2;
			pos = 0;
		}
		return left;
	}

	/** Up to NEAR - 1 distinct neighbours a side; one more marks "too many" (-2 in the last slot). */
	private void nearAdd(int r, int side, int o) {
		int at = (r * 2 + side) * NEAR;
		for (int q = 0; q < NEAR; q++) {
			int v = near[at + q];
			if (v == o || v == -2) return;
			if (v == -1) {
				near[at + q] = q == NEAR - 1 ? -2 : o;
				return;
			}
		}
	}

	/**
	 * A patch is a throat when the space opens on both sides of it: to the exterior, or into a patch more than twice its area that is
	 * itself pinched towards it (less than half of that patch touches anything on this side: a doorway into a room, not the gap beside
	 * a pillar); a neighbour between one and two times its area is the same passage going on, and is followed.
	 */
	private long decide(long left) {
		int r = pos;
		for (; r < patches && left > 0; r++, left--) {
			throat[r] = parent[r] == r && area[r] <= THROAT_MAX && opens(r, 1, area[r], 0) && opens(r, 0, area[r], 0);
		}
		pos = r;
		if (r == patches) {
			// kept for the marking while the next axis is labelled (or by mark() after the last)
			boolean[] swap = lastThroat;
			lastThroat = throat;
			throat = swap;
			stage = 0;
			pos = 0;
			axisStep++;
		}
		return left;
	}

	private boolean opens(int r, int side, int v, int depth) {
		if (side == 1 ? seaPlus[r] : seaMinus[r]) return true;
		if (depth > 512) return false;
		int at = (r * 2 + side) * NEAR;
		for (int q = 0; q < NEAR; q++) {
			int o = near[at + q];
			if (o < 0) break;
			if (area[o] > 2 * v && 2 * (side == 1 ? openMinus[o] : openPlus[o]) < area[o]) return true;
		}
		for (int q = 0; q < NEAR; q++) {
			int o = near[at + q];
			if (o < 0) break;
			if (area[o] >= v && area[o] <= 2 * v && opens(o, side, v, depth + 1)) return true;
		}
		return false;
	}

	/** The throats of the last axis. */
	private long mark(long left) {
		int c = pos;
		for (; c < n && left > 0; c++, left--) {
			if (cell[c] == UNASSIGNED && lastThroat[queue[c]]) flag[c] |= THROAT;
		}
		pos = c;
		if (c == n) {
			pos = 0;
			axisStep++;
		}
		return left;
	}

	private long rooms(long left) {
		while (left > 0) {
			if (!inComponent) {
				int i = pos;
				long stop = left >= n ? n : Math.min((long) n, i + left * 4);
				while (i < stop && !(cell[i] == UNASSIGNED && (flag[i] & THROAT) == 0 && room[i] < 0)) i++;
				left -= Math.min(left, (i - pos) / 4 + 1);
				pos = i;
				if (i == n) {
					next();
					return left;
				}
				if (!(cell[i] == UNASSIGNED && (flag[i] & THROAT) == 0 && room[i] < 0)) return left;
				inComponent = true;
				head = tail = 0;
				if (rooms == roomVolume.length) roomVolume = Arrays.copyOf(roomVolume, rooms * 2);
				roomVolume[rooms] = 0;
				room[i] = rooms;
				queue[tail++] = i;
			}
			while (head < tail && left > 0) {
				int i = queue[head++];
				left--;
				roomVolume[rooms]++;
				// an interior cell is never on the grid's edge
				roomCell(i - 1);
				roomCell(i + 1);
				roomCell(i - nx);
				roomCell(i + nx);
				roomCell(i - layer);
				roomCell(i + layer);
			}
			if (head == tail) {
				rooms++;
				inComponent = false;
			}
		}
		return left;
	}

	private void roomCell(int j) {
		if (cell[j] == UNASSIGNED && (flag[j] & THROAT) == 0 && room[j] < 0) {
			room[j] = rooms;
			queue[tail++] = j;
		}
	}

	/** Each connected group of throat cells joins the largest room it touches (the lowest numbered of equals), or is a room itself. */
	private long blobs(long left) {
		while (left > 0) {
			if (!inComponent) {
				int i = pos;
				long stop = left >= n ? n : Math.min((long) n, i + left * 4);
				while (i < stop && !((flag[i] & (THROAT | BLOB)) == THROAT)) i++;
				left -= Math.min(left, (i - pos) / 4 + 1);
				pos = i;
				if (i == n) {
					next();
					return left;
				}
				if ((flag[i] & (THROAT | BLOB)) != THROAT) return left;
				inComponent = true;
				head = tail = 0;
				blobBest = -1;
				flag[i] |= BLOB;
				queue[tail++] = i;
			}
			while (head < tail && left > 0) {
				int i = queue[head++];
				left--;
				blobCell(i - 1);
				blobCell(i + 1);
				blobCell(i - nx);
				blobCell(i + nx);
				blobCell(i - layer);
				blobCell(i + layer);
			}
			if (head == tail) {
				int id = blobBest;
				if (id < 0) {
					if (rooms == roomVolume.length) roomVolume = Arrays.copyOf(roomVolume, rooms * 2);
					roomVolume[rooms] = tail;
					id = rooms++;
				}
				for (int q = 0; q < tail; q++) room[queue[q]] = id;
				inComponent = false;
			}
		}
		return left;
	}

	private void blobCell(int j) {
		if (cell[j] != UNASSIGNED) return;
		short f = flag[j];
		if ((f & THROAT) != 0) {
			if ((f & BLOB) == 0) {
				flag[j] = (short) (f | BLOB);
				queue[tail++] = j;
			}
			return;
		}
		int r = room[j];
		// a room found by rooms(): its volume there, not what blobs have added since (the order of the blobs does not matter)
		if (r >= 0 && (blobBest < 0 || roomVolume[r] > roomVolume[blobBest] || (roomVolume[r] == roomVolume[blobBest] && r < blobBest))) blobBest = r;
	}

	// --- greedy boxes, each inside one room ---

	private long boxUnits(long left) {
		int i = pos;
		while (i < n && left > 0) {
			if (cell[i] != UNASSIGNED) {
				i++;
				left--;
				continue;
			}
			int x = i % nx, t = i / nx, z = t % nz, y = t / nz;
			final int r = room[i];
			int x1 = x + 1;
			while (x1 < nx && x1 - x < MAX_RUN && free(i + (x1 - x), r)) x1++;
			int z1 = z + 1;
			grow: while (z1 < nz && (x1 - x) * (z1 - z + 1) <= MAX_SLAB) {
				int row = i + (z1 - z) * nx;
				for (int k = 0; k < x1 - x; k++) if (!free(row + k, r)) break grow;
				z1++;
			}
			int y1 = y + 1;
			grow: while (y1 < ny && (x1 - x) * (z1 - z) * (y1 - y + 1) <= MAX_BOX) {
				for (int zz = z; zz < z1; zz++) {
					int row = x + nx * (zz + nz * y1);
					for (int k = 0; k < x1 - x; k++) if (!free(row + k, r)) break grow;
				}
				y1++;
			}
			int id = units.size();
			unitRoom.add(r);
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

	/** An interior cell not yet in a box, of room r. */
	private boolean free(int c, int r) {
		return cell[c] == UNASSIGNED && room[c] == r;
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
		// pools = the rooms, numbered in the order of their first unit
		int[] poolOfRoom = new int[rooms];
		Arrays.fill(poolOfRoom, -1);
		int[] unitPool = new int[units.size()];
		int pools = 0;
		for (int u = 0; u < unitPool.length; u++) {
			int r = unitRoom.get(u);
			if (poolOfRoom[r] < 0) poolOfRoom[r] = pools++;
			unitPool[u] = poolOfRoom[r];
		}
		result = new AircTopology(grid, units.toArray(new AircBox[0]), portals.toArray(new AircPortal[0]), envelope.toArray(new AircBox[0]), cell, unitPool,
				solidCells, interiorCells);
		phase = P_DONE;
	}
}
