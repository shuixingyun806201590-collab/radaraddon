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
 * Pools (a pool has one water level and one air space): the interior is cut where it narrows, in two steps. First a watershed of the
 * cells' sections (the section of a cell is the smallest of the three cross-sections through it) gives candidate pools: it never joins
 * two spaces across a narrowing, but may cut a room that only looks narrow somewhere. Then every opening between two candidates is
 * judged on its own: it stays only if it is a neck (see {@link #NECK_MAX}), otherwise the two are one pool. Units: the cells of each
 * candidate merged greedily into boxes (x, then z, then y; ascending y, z, x), deterministic. Openings: per unit face, the cells facing
 * another unit or the exterior, merged into rectangles. Envelope: solid and interior cells merged into boxes the same way. Top-level;
 * no state outside the instance.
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
	/**
	 * An opening between two pools is a neck, and keeps them apart, when its area is at most NECK_MAX cells and each side contains a
	 * box of its own cells whose smallest face is at least one and a half times the opening (the space really is wider than the
	 * opening, both ways across it; such a box also holds at least four times the opening's area in cells). A wider gap, or one into a
	 * space no wider than itself (the end of a passage, the stretch of a ring between two of its corners), makes the two one pool.
	 */
	public static final int NECK_MAX = 64;
	/** Sections are counted up to this (one and a half times NECK_MAX: wide enough beside any neck). */
	public static final int SECTION_CAP = 96;
	/** The grid the job takes at most (15 bytes a cell while it runs, and 4 for every interior cell). */
	public static final int MAX_CELLS = 1 << 24;
	private static final short SOLID = 1, T1 = 2, T2 = 4, C3 = 8, UP = 16, DOWN = 32, EXT = 64, SEEN = 128, ENV = 256;
	private static final int UNASSIGNED = -3, VISITING = -2;

	private static final int P_INIT = 0, P_LINE_X = 1, P_LINE_Z = 2, P_LINE_Y = 3, P_SEED_UP = 4, P_FLOOD_UP = 5, P_SEED_DOWN = 6, P_FLOOD_DOWN = 7,
			P_GROW_X = 8, P_GROW_Z = 9, P_GROW_Y = 10, P_NOOKS = 11, P_CELLS = 12, P_SECTIONS = 13, P_POOLS = 14, P_UNITS = 15, P_ENVELOPE = 16,
			P_PORTALS = 17, P_REFINE = 18, P_DONE = 19;
	/**
	 * First cut: a basin stands as a room beside a passage of section v when at some level L >= 1.5 v it has at least 4 v cells, that is
	 * min(8 L, 3 V) >= 12 v. The second cut asks more (a box, not a count of cells), so the first never joins what the second would keep.
	 */
	private static final int RANK_LEVEL = 8, RANK_VOLUME = 3, RANK_NEED = 12;
	/** Second cut: at most this many rounds of joining; an opening of more rectangles than OPENING_PARTS is taken as one piece. */
	private static final int REFINE_ROUNDS = 8, OPENING_PARTS = 64;

	private final AircGrid grid;
	private final int nx, ny, nz, layer, n;
	private final short[] flag;
	private final int[] cell;
	private final int[] queue;
	/** The basin, in the end the candidate pool, of each interior cell (-1 not yet). */
	private final int[] room;
	/** The section of each interior cell. */
	private final byte[] sect;
	/** The patches of the cross-sections of one axis at a time, and the areas of the axis before. */
	private int[] parent = new int[1024], area = new int[1024], lastArea = new int[1024];
	private int patches, axisStep, stage;
	/** The interior cells by section, widest first; level l is order[levelStart[l] .. levelStart[l - 1]). */
	private int[] order;
	private final int[] levelStart = new int[SECTION_CAP + 2], levelFill = new int[SECTION_CAP + 2];
	private int level, sub, bk, patchBest, patchId, touched;
	private int[] bParent = new int[256], bVol = new int[256], bQ = new int[256], bCand = new int[256], gain = new int[256], gainList = new int[256];
	private long[] bSum = new long[256];
	private int basins;
	private int rooms;
	/** The basin of each unit; in the second cut, the candidate pool. */
	private int[] unitRooms = new int[64];
	private int phase, pos, head, tail, compStart, compFaces, round;
	private boolean yield;
	private int listing, betCount;
	private boolean wAll;
	// the second cut
	private int[] rp, rCert, rExact, rPartner, rPartnerArea, rBounds, rWide, bet, grp, grpArea, chainHead, chainNext, chainCount, ask, tooBig, failed;
	private long[] rVol, chainKey;
	private boolean[] rFails;
	private int betN, askN, tooBigN, failedN, rsub, rround, merges, chainAt, wAxis, wPhase, wAt;
	private int[] parts = new int[OPENING_PARTS], stackStart, stackHeight;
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
		this.sect = new byte[n];
		// the outermost cells must come out as exterior (no interior cell on the grid's edge): AircGrid.ofBounds leaves the margin
		for (int y = 0; y < ny; y++) {
			for (int z = 0; z < nz; z++) {
				boolean edge = y < AircGrid.PAD || y >= ny - AircGrid.PAD || z < AircGrid.PAD || z >= nz - AircGrid.PAD;
				int row = nx * (z + nz * y);
				for (int x = 0; x < nx; x++) {
					if (!edge && x == AircGrid.PAD) x = Math.max(x, nx - AircGrid.PAD);
					if (x < nx && grid.solidAt(row + x)) throw new IllegalArgumentException("the hull grid needs a free margin of " + AircGrid.PAD + " cells on every side");
				}
			}
		}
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
	 * Does about {@code budget} cells of work (a little over: a row, a box, the pairing of one opening's pieces are not cut in the
	 * middle); true when finished. Every stage is linear in the cells. Putting the result together at the end is one piece of work,
	 * linear in the units and portals, and has a call to itself.
	 */
	public boolean step(long budget) {
		long left = Math.max(1, budget);
		yield = false;
		while (left > 0 && phase != P_DONE && !yield) {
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
				case P_SECTIONS -> left = sections(left);
				case P_POOLS -> left = pools(left);
				case P_UNITS -> left = boxUnits(left);
				case P_ENVELOPE -> left = boxEnvelope(left);
				case P_PORTALS -> left = extractPortals(left);
				case P_REFINE -> left = refine(left);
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

	// --- the interior cells, each with no pool yet and a section to be found ---

	private long cells(long left) {
		int c = pos;
		for (; c < n && left > 0; c++, left--) {
			short f = flag[c];
			room[c] = -1;
			if ((f & SOLID) != 0) cell[c] = AircTopology.CELL_SOLID;
			else if ((f & EXT) != 0) cell[c] = AircTopology.CELL_EXTERIOR;
			else {
				cell[c] = UNASSIGNED;
				sect[c] = SECTION_CAP;
				interiorCells++;
			}
		}
		pos = c;
		if (c == n) next();
		return left;
	}

	// --- sections: for an axis, every plane across it is cut into its connected patches of interior cells; the section of a cell is the
	// smallest of its three patches' areas, counted up to SECTION_CAP. A doorway's cells have the doorway's area (their patch in the
	// wall's plane), a passage's cells its cross-section, a room's cells the room's narrowest cross-section or more. All passes run
	// through the cells in memory order. ---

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
	}

	/** The three axes in turn (x, z, y): label the planes of one, taking in the areas of the axis before; count; then take in the last. */
	private long sections(long left) {
		while (left > 0 && axisStep <= 3) {
			if (axisStep == 3) left = fold(left);
			else if (stage == 0) left = label(left, axisStep == 0 ? 0 : axisStep == 1 ? 2 : 1);
			else left = count(left);
		}
		if (axisStep > 3) {
			axisStep = 0;
			stage = 0;
			next();
		}
		return left;
	}

	/**
	 * queue[c] = a patch id for interior cell c: that of the cell before it in its plane (along the first of the two in-plane axes),
	 * else a new one; joined with the patch of the cell before it along the second. An interior cell is never on the grid's edge (the
	 * margin is exterior). The cell still holds its patch of the axis before when it is visited: that patch's area is taken in now.
	 */
	private long label(long left, int axis) {
		// the two in-plane steps back
		int s1 = axis == 0 ? nx : 1, s2 = axis == 1 ? nx : layer;
		if (pos == 0) patches = 0;
		boolean foldLast = axisStep > 0;
		int c = pos;
		for (; c < n && left > 0; c++, left--) {
			if (cell[c] != UNASSIGNED) continue;
			if (foldLast) {
				int a = lastArea[queue[c]];
				if (a < sect[c]) sect[c] = (byte) a;
			}
			int r;
			if (cell[c - s1] == UNASSIGNED) {
				r = queue[c - s1];
			} else {
				r = patches++;
				patchArrays(patches);
				parent[r] = r;
				area[r] = 0;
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

	/** Every cell to its patch's root, and the areas. */
	private long count(long left) {
		int c = pos;
		for (; c < n && left > 0; c++, left--) {
			if (cell[c] != UNASSIGNED) continue;
			int r = find(queue[c]);
			queue[c] = r;
			area[r]++;
		}
		pos = c;
		if (c == n) {
			// kept while the next axis is labelled (or for fold() after the last)
			int[] swap = lastArea;
			lastArea = area;
			area = swap.length >= parent.length ? swap : new int[parent.length];
			stage = 0;
			pos = 0;
			axisStep++;
		}
		return left;
	}

	/** The areas of the last axis. */
	private long fold(long left) {
		int c = pos;
		for (; c < n && left > 0; c++, left--) {
			if (cell[c] != UNASSIGNED) continue;
			int a = lastArea[queue[c]];
			if (a < sect[c]) sect[c] = (byte) a;
		}
		pos = c;
		if (c == n) {
			pos = 0;
			axisStep++;
		}
		return left;
	}

	// --- pools, first cut: a watershed of the sections. The levels are taken widest first. The connected patches of a level's cells
	// each go whole to the best basin they touch (one of wider cells), or start a new basin. Where two basins then touch, a weak one (not
	// a room beside a passage of this level's section, see RANK_NEED) is joined: weak ones with each other, then with the best standing
	// one beside them; above NECK_MAX all that touch are joined. What is left apart at the end are the candidate pools: their boundaries
	// lie where a narrower stretch meets a wider space, which is where the geometry has an opening. ---

	private int bfind(int r) {
		while (bParent[r] != r) {
			bParent[r] = bParent[bParent[r]];
			r = bParent[r];
		}
		return r;
	}

	private int basin() {
		if (basins == bParent.length) {
			int cap = basins * 2;
			bParent = Arrays.copyOf(bParent, cap);
			bVol = Arrays.copyOf(bVol, cap);
			bQ = Arrays.copyOf(bQ, cap);
			bCand = Arrays.copyOf(bCand, cap);
			gain = Arrays.copyOf(gain, cap);
			gainList = Arrays.copyOf(gainList, cap);
			bSum = Arrays.copyOf(bSum, cap);
		}
		int id = basins++;
		bParent[id] = id;
		bVol[id] = 0;
		bQ[id] = 0;
		bSum[id] = 0;
		bCand[id] = -1;
		gain[id] = 0;
		return id;
	}

	/** The order of two basins: the bigger, then the wider, then the one with more wide cells; only then the number (b < 0: none yet). */
	private boolean better(int a, int b) {
		if (b < 0) return true;
		if (bVol[a] != bVol[b]) return bVol[a] > bVol[b];
		if (bQ[a] != bQ[b]) return bQ[a] > bQ[b];
		if (bSum[a] != bSum[b]) return bSum[a] > bSum[b];
		return a < b;
	}

	private int union(int a, int b) {
		if (b < a) {
			int t = a;
			a = b;
			b = t;
		}
		bParent[b] = a;
		bVol[a] += bVol[b];
		bSum[a] += bSum[b];
		if (bQ[b] > bQ[a]) bQ[a] = bQ[b];
		return a;
	}

	private boolean weak(int r) {
		return RANK_NEED * level > bQ[r];
	}

	private long pools(long left) {
		while (left > 0 && phase == P_POOLS) {
			switch (sub) {
				case 0 -> left = levelCount(left);
				case 1 -> left = levelOrder(left);
				case 2 -> left = levelPatches(left);
				case 3 -> left = levelGains(left);
				case 4 -> left = levelMeet(left);
				case 5 -> left = levelOffers(left);
				case 6 -> left = levelJoin(left);
				case 7 -> left = levelRank(left);
				default -> left = poolsEnd(left);
			}
		}
		return left;
	}

	private long levelCount(long left) {
		int c = pos;
		for (; c < n && left > 0; c++, left--) if (cell[c] == UNASSIGNED) levelStart[sect[c]]++;
		pos = c;
		if (c == n) {
			int at = 0;
			for (int l = SECTION_CAP; l >= 1; l--) {
				int cells = levelStart[l];
				levelStart[l] = levelFill[l] = at;
				at += cells;
			}
			levelStart[0] = at;
			order = new int[at];
			pos = 0;
			sub = 1;
		}
		return left;
	}

	private long levelOrder(long left) {
		int c = pos;
		for (; c < n && left > 0; c++, left--) if (cell[c] == UNASSIGNED) order[levelFill[sect[c]]++] = c;
		pos = c;
		if (c == n) {
			level = SECTION_CAP;
			enterLevel();
		}
		return left;
	}

	/** On to the widest level not yet done that has cells, or to the end. */
	private void enterLevel() {
		while (level >= 1 && levelStart[level] == levelStart[level - 1]) level--;
		pos = 0;
		if (level < 1) {
			sub = 8;
			return;
		}
		sub = 2;
		bk = levelStart[level];
		inComponent = false;
		touched = 0;
	}

	/** The connected patches of the level's cells, each to the best basin beside it (as ranked when the level began) or a new one. */
	private long levelPatches(long left) {
		final int end = levelStart[level - 1];
		while (left > 0) {
			if (!inComponent) {
				while (bk < end && left > 0 && room[order[bk]] != -1) {
					bk++;
					left--;
				}
				if (bk == end) {
					sub = 3;
					pos = 0;
					return left;
				}
				if (room[order[bk]] != -1) return left;
				int c0 = order[bk];
				inComponent = true;
				stage = 0;
				head = tail = 0;
				patchBest = -1;
				room[c0] = VISITING;
				queue[tail++] = c0;
			}
			if (stage == 0) {
				while (head < tail && left > 0) {
					int i = queue[head++];
					left -= 2;
					gather(i - 1);
					gather(i + 1);
					gather(i - nx);
					gather(i + nx);
					gather(i - layer);
					gather(i + layer);
				}
				if (head == tail) {
					patchId = patchBest >= 0 ? patchBest : basin();
					stage = 1;
					head = 0;
				}
			}
			if (stage == 1) {
				while (head < tail && left > 0) {
					room[queue[head++]] = patchId;
					left--;
				}
				if (head == tail) {
					// counted in when the whole level is placed, so the ranking does not depend on the order of the patches
					if (gain[patchId] == 0) gainList[touched++] = patchId;
					gain[patchId] += tail;
					inComponent = false;
					stage = 0;
				}
			}
		}
		return left;
	}

	/** A neighbour of a cell of the patch being gathered: another cell of the level joins it, a placed (wider) cell offers its basin. */
	private void gather(int j) {
		int rj = room[j];
		if (rj == -1) {
			if (sect[j] == level) {
				room[j] = VISITING;
				queue[tail++] = j;
			}
		} else if (rj >= 0) {
			int r = bfind(rj);
			if (r != patchBest && better(r, patchBest)) patchBest = r;
		}
	}

	private long levelGains(long left) {
		int q = pos;
		for (; q < touched && left > 0; q++, left--) {
			int id = gainList[q];
			bVol[id] += gain[id];
			bSum[id] += (long) gain[id] * level;
			gain[id] = 0;
		}
		pos = q;
		if (q == touched) {
			touched = 0;
			bk = levelStart[level];
			sub = 4;
		}
		return left;
	}

	/** Where basins touch at this level: above NECK_MAX all are joined; else the weak ones with each other. */
	private long levelMeet(long left) {
		final int end = levelStart[level - 1];
		final boolean all = level > NECK_MAX;
		int k = bk;
		for (; k < end && left > 0; k++, left -= 2) {
			int c = order[k];
			int r = bfind(room[c]);
			if (!all && !weak(r)) continue;
			r = join(r, c - 1, all);
			r = join(r, c + 1, all);
			r = join(r, c - nx, all);
			r = join(r, c + nx, all);
			r = join(r, c - layer, all);
			join(r, c + layer, all);
		}
		bk = k;
		if (k == end) {
			bk = levelStart[level];
			tail = 0;
			sub = all ? 7 : 5;
		}
		return left;
	}

	private int join(int r, int j, boolean all) {
		int rj = room[j];
		if (rj < 0) return r;
		rj = bfind(rj);
		return rj == r || !(all || weak(rj)) ? r : union(r, rj);
	}

	/** Each weak basin notes the best standing one it touches. */
	private long levelOffers(long left) {
		final int end = levelStart[level - 1];
		int k = bk;
		for (; k < end && left > 0; k++, left -= 2) {
			int c = order[k];
			int r = bfind(room[c]);
			offer(r, c - 1);
			offer(r, c + 1);
			offer(r, c - nx);
			offer(r, c + nx);
			offer(r, c - layer);
			offer(r, c + layer);
		}
		bk = k;
		if (k == end) {
			head = 0;
			sub = 6;
		}
		return left;
	}

	private void offer(int ra, int j) {
		int rj = room[j];
		if (rj < 0) return;
		int rb = bfind(rj);
		if (ra == rb) return;
		boolean wa = weak(ra), wb = weak(rb);
		if (wa == wb) return;
		int w = wa ? ra : rb, s = wa ? rb : ra;
		int was = bCand[w];
		if (was < 0) {
			bCand[w] = s;
			queue[tail++] = w;
		} else if (was != s && better(s, was)) bCand[w] = s;
	}

	/** ... and is joined to it. */
	private long levelJoin(long left) {
		while (head < tail && left > 0) {
			int w = queue[head++];
			left--;
			int s = bfind(bCand[w]);
			bCand[w] = -1;
			int rw = bfind(w);
			if (rw != s) union(rw, s);
		}
		if (head == tail) {
			bk = levelStart[level];
			sub = 7;
		}
		return left;
	}

	/** What each basin with cells of this level now stands for: its cells down to this level, as a room beside narrower passages. */
	private long levelRank(long left) {
		final int end = levelStart[level - 1];
		int k = bk;
		for (; k < end && left > 0; k++, left--) {
			int r = bfind(room[order[k]]);
			int q = Math.min(RANK_LEVEL * level, RANK_VOLUME * bVol[r]);
			if (q > bQ[r]) bQ[r] = q;
		}
		bk = k;
		if (k == end) {
			level--;
			enterLevel();
		}
		return left;
	}

	private long poolsEnd(long left) {
		int c = pos;
		for (; c < n && left > 0; c++, left--) if (cell[c] == UNASSIGNED) room[c] = bfind(room[c]);
		pos = c;
		if (c == n) {
			rooms = basins;
			order = null;
			sub = 0;
			next();
		}
		return left;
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
			if (id == unitRooms.length) unitRooms = Arrays.copyOf(unitRooms, id * 2);
			unitRooms[id] = r;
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
		if (pos >= units.size()) {
			next();
			// the second cut starts in a call of its own
			yield = true;
		}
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

	// --- pools, second cut. An opening between two candidate pools = the portals between them that hang together (two rectangles
	// sharing a stretch of edge, in one plane or round a corner). Every opening is judged on its own (see NECK_MAX): a pool that is
	// not wide enough for one of its openings is joined to the pool across its largest opening, and two pools across an opening over
	// NECK_MAX are joined; round after round until nothing is joined. "Wide enough" is exact: the largest smallest-face of
	// any box of the pool's cells, found only where the pool's own units do not already show such a box. ---

	private int rfind(int r) {
		while (rp[r] != r) {
			rp[r] = rp[rp[r]];
			r = rp[r];
		}
		return r;
	}

	private long refine(long left) {
		while (left > 0 && phase == P_REFINE && !yield) {
			switch (rsub) {
				case 0 -> left = refineStats(left);
				case 1 -> left = refineCollect(left);
				case 2 -> left = refineChains(left);
				case 3 -> left = refineGroups(left);
				case 4 -> left = refineAreas(left);
				case 5 -> left = refineAsk(left);
				case 6 -> left = refineWidths(left);
				case 7 -> left = refineJudge(left);
				case 8 -> left = refineJoin(left);
				default -> finish();
			}
		}
		return left;
	}

	/** Each candidate pool's volume, bounds, and the largest smallest-face among its units (a box it certainly contains). */
	private long refineStats(long left) {
		int nu = units.size();
		if (listing < 10) {
			// the candidates are numbered afresh, in the order of their first unit: there are no more of them than units. Their lists
			// are as long as the units are many: each is made in a call of its own.
			switch (listing++) {
				case 0 -> rp = new int[nu];
				case 1 -> rVol = new long[nu];
				case 2 -> rCert = new int[nu];
				case 3 -> rExact = new int[nu];
				case 4 -> rPartner = new int[nu];
				case 5 -> rPartnerArea = new int[nu];
				case 6 -> rFails = new boolean[nu];
				case 7 -> rBounds = new int[nu * 6];
				case 8 -> rWide = new int[nu];
				default -> {
					int longest = Math.max(nx, Math.max(ny, nz)) + 1;
					stackStart = new int[longest];
					stackHeight = new int[longest];
					rooms = 0;
				}
			}
			yield = true;
			return left;
		}
		int u = pos;
		for (; u < nu && left > 0; u++, left -= 4) {
			// bCand is all -1 after the first cut: it holds the new number of each basin that is a candidate
			int basin = unitRooms[u], r = bCand[basin];
			if (r < 0) {
				r = bCand[basin] = rooms++;
				rp[r] = r;
				rExact[r] = -1;
			}
			unitRooms[u] = r;
			AircBox b = units.get(u);
			int dx = b.x1 - b.x0, dy = b.y1 - b.y0, dz = b.z1 - b.z0;
			int o = r * 6;
			if (rVol[r] == 0) {
				rBounds[o] = b.x0;
				rBounds[o + 1] = b.y0;
				rBounds[o + 2] = b.z0;
				rBounds[o + 3] = b.x1;
				rBounds[o + 4] = b.y1;
				rBounds[o + 5] = b.z1;
			} else {
				rBounds[o] = Math.min(rBounds[o], b.x0);
				rBounds[o + 1] = Math.min(rBounds[o + 1], b.y0);
				rBounds[o + 2] = Math.min(rBounds[o + 2], b.z0);
				rBounds[o + 3] = Math.max(rBounds[o + 3], b.x1);
				rBounds[o + 4] = Math.max(rBounds[o + 4], b.y1);
				rBounds[o + 5] = Math.max(rBounds[o + 5], b.z1);
			}
			rVol[r] += (long) dx * dy * dz;
			rCert[r] = Math.max(rCert[r], Math.min(dx * dy, Math.min(dy * dz, dx * dz)));
		}
		pos = u;
		if (u == nu) {
			rround = 0;
			rsub = 1;
			pos = 0;
			listing = 0;
		}
		return left;
	}

	private int poolOf(int unit) {
		return rfind(unitRooms[unit]);
	}

	/**
	 * The portals between two different pools, as things stand this round: counted, then listed. The lists are as long as those
	 * portals are many, so each is made in a call of its own (making one is one piece of work).
	 */
	private long refineCollect(long left) {
		int np = portals.size();
		int i = pos;
		if (listing == 0) {
			if (pos == 0) betCount = 0;
			for (; i < np && left > 0; i++, left -= 4) {
				AircPortal p = portals.get(i);
				if (p.a >= 0 && p.b >= 0 && poolOf(p.a) != poolOf(p.b)) betCount++;
			}
			pos = i;
			if (i < np) return left;
			if (betCount == 0) {
				refineEnd();
				return left;
			}
			listing = 1;
		}
		if (listing < 10) {
			int size = Integer.highestOneBit(betCount * 2 + 2) << 1;
			switch (listing++) {
				case 1 -> bet = bet != null && bet.length >= betCount ? bet : new int[betCount];
				case 2 -> grp = grp != null && grp.length >= betCount ? grp : new int[betCount];
				case 3 -> grpArea = grpArea != null && grpArea.length >= betCount ? grpArea : new int[betCount];
				case 4 -> chainNext = chainNext != null && chainNext.length >= betCount ? chainNext : new int[betCount];
				case 5 -> tooBig = tooBig != null && tooBig.length >= betCount ? tooBig : new int[betCount];
				case 6 -> {
					if (chainKey == null || chainKey.length != size) chainKey = new long[size];
					Arrays.fill(chainKey, -1);
				}
				case 7 -> chainHead = chainHead != null && chainHead.length == size ? chainHead : new int[size];
				case 8 -> {
					if (chainCount == null || chainCount.length != size) chainCount = new int[size];
					else Arrays.fill(chainCount, 0);
				}
				default -> {
					Arrays.fill(rFails, 0, rooms, false);
					Arrays.fill(rPartner, 0, rooms, -1);
					Arrays.fill(rPartnerArea, 0, rooms, 0);
					askN = tooBigN = failedN = betN = 0;
					pos = 0;
				}
			}
			yield = true;
			return left;
		}
		for (; i < np && left > 0; i++, left -= 4) {
			AircPortal p = portals.get(i);
			if (p.a < 0 || p.b < 0 || poolOf(p.a) == poolOf(p.b)) continue;
			grp[betN] = betN;
			grpArea[betN] = 0;
			bet[betN++] = i;
		}
		pos = i;
		if (i == np) {
			listing = 0;
			rsub = 2;
			pos = 0;
		}
		return left;
	}

	/** ... chained by the pair of pools they lie between. */
	private long refineChains(long left) {
		int mask = chainKey.length - 1;
		int i = pos;
		for (; i < betN && left > 0; i++, left -= 8) {
			AircPortal p = portals.get(bet[i]);
			int ra = poolOf(p.a), rb = poolOf(p.b);
			long key = ((long) Math.min(ra, rb) << 32) | Math.max(ra, rb);
			int slot = (int) ((key * 0x9E3779B97F4A7C15L) >>> 40) & mask;
			while (chainKey[slot] != key && chainKey[slot] != -1) slot = (slot + 1) & mask;
			if (chainKey[slot] == -1) {
				chainKey[slot] = key;
				chainHead[slot] = -1;
			}
			chainNext[i] = chainHead[slot];
			chainHead[slot] = i;
			chainCount[slot]++;
		}
		pos = i;
		if (i == betN) {
			rsub = 3;
			pos = 0;
			chainAt = -2;
		}
		return left;
	}

	private int gfind(int g) {
		while (grp[g] != g) {
			grp[g] = grp[grp[g]];
			g = grp[g];
		}
		return g;
	}

	private void gjoin(int a, int b) {
		int ga = gfind(a), gb = gfind(b);
		if (ga != gb) grp[Math.max(ga, gb)] = Math.min(ga, gb);
	}

	/** Do two portals share a stretch of edge (or overlap)? Their closed extents meet in more than a point. */
	private boolean touching(AircPortal p, AircPortal q) {
		int positive = 0;
		for (int k = 0; k < 3; k++) {
			int lo = Math.max(low(p, k), low(q, k)), hi = Math.min(high(p, k), high(q, k));
			if (hi < lo) return false;
			if (hi > lo) positive++;
		}
		return positive >= 1;
	}

	private static int low(AircPortal p, int k) {
		return k == p.axis ? p.plane : k == p.uAxis() ? p.u0 : p.v0;
	}

	private static int high(AircPortal p, int k) {
		return k == p.axis ? p.plane : k == p.uAxis() ? p.u1 : p.v1;
	}

	/** The portals of each pair of pools are grouped into openings. */
	private long refineGroups(long left) {
		int slots = chainKey.length;
		while (left > 0 && pos < slots) {
			int slot = pos;
			if (chainKey[slot] == -1) {
				pos++;
				left--;
				continue;
			}
			int m = chainCount[slot];
			if (m <= OPENING_PARTS) {
				int k = 0;
				for (int i = chainHead[slot]; i >= 0; i = chainNext[i]) parts[k++] = i;
				for (int i = 0; i < m; i++) {
					AircPortal p = portals.get(bet[parts[i]]);
					for (int j = i + 1; j < m; j++) if (touching(p, portals.get(bet[parts[j]]))) gjoin(parts[i], parts[j]);
				}
				left -= 4 + 4L * m * m;
				pos++;
			} else {
				// too many pieces to pair up: one opening
				if (chainAt == -2) chainAt = chainNext[chainHead[slot]];
				while (chainAt >= 0 && left > 0) {
					gjoin(chainHead[slot], chainAt);
					chainAt = chainNext[chainAt];
					left--;
				}
				if (chainAt < 0) {
					chainAt = -2;
					pos++;
				}
			}
		}
		if (pos == slots) {
			rsub = 4;
			pos = 0;
		}
		return left;
	}

	private long refineAreas(long left) {
		int i = pos;
		for (; i < betN && left > 0; i++, left -= 4) grpArea[gfind(i)] += portals.get(bet[i]).area();
		pos = i;
		if (i == betN) {
			rsub = 5;
			pos = 0;
		}
		return left;
	}

	/** The widest any box in the pool's bounds could be: no wider than the two shortest sides of the bounds. */
	private int widestPossible(int r) {
		int o = r * 6;
		int dx = rBounds[o + 3] - rBounds[o], dy = rBounds[o + 4] - rBounds[o + 1], dz = rBounds[o + 5] - rBounds[o + 2];
		return Math.min(dx * dy, Math.min(dy * dz, dx * dz));
	}

	/** Which pools need their width found exactly: the units do not show a box wide enough for an opening, and one could exist. */
	private long refineAsk(long left) {
		int i = pos;
		for (; i < betN && left > 0; i++, left -= 4) {
			if (grp[i] != i) continue;
			int t = grpArea[i];
			if (t > NECK_MAX) continue;
			AircPortal p = portals.get(bet[i]);
			askWidth(poolOf(p.a), t);
			askWidth(poolOf(p.b), t);
		}
		pos = i;
		if (i == betN) {
			rsub = 6;
			pos = 0;
			wAxis = -1;
			// pool by pool over its bounds, or the whole grid once: whichever is less work
			long sum = 0;
			for (int q = 0; q < askN && sum <= n; q++) {
				int o = ask[q] * 6;
				sum += (long) (rBounds[o + 3] - rBounds[o]) * (rBounds[o + 4] - rBounds[o + 1]) * (rBounds[o + 5] - rBounds[o + 2]);
			}
			wAll = sum > n;
		}
		return left;
	}

	private void askWidth(int r, int t) {
		if (rExact[r] != -1 || 2 * rCert[r] >= 3 * t || 2 * widestPossible(r) < 3 * t) return;
		rExact[r] = -2;
		if (ask == null || askN == ask.length) ask = ask == null ? new int[16] : Arrays.copyOf(ask, askN * 2);
		ask[askN++] = r;
	}

	/**
	 * The exact widths asked for. Over a region (a pool's bounds; or, when the bounds of the pools asked for add up to more than the
	 * grid, the whole grid once for all of them): room[c] = the asked pool of cell c, else -1; then for each axis the largest square of
	 * one pool's cells ending at each cell of each plane across the axis (kept in queue), and along every line of the axis the best run
	 * of planes: a square of side s through len planes is a box whose smallest face is s * min(s, len). Over the three axes this is the
	 * largest smallest-face of any box of the pool. The work is linear in the grid whatever the pools' shapes.
	 */
	private long refineWidths(long left) {
		while (left > 0 && pos < askN) {
			final int root = wAll ? -1 : ask[pos], o = wAll ? 0 : root * 6;
			if (wAxis < 0) {
				wAxis = 0;
				wPhase = -1;
				wAt = 0;
			}
			final int[] lo = wAll ? new int[3] : new int[]{rBounds[o], rBounds[o + 1], rBounds[o + 2]};
			final int[] len = wAll ? new int[]{nx, ny, nz} : new int[]{rBounds[o + 3] - lo[0], rBounds[o + 4] - lo[1], rBounds[o + 5] - lo[2]};
			final int[] stride = {1, layer, nx};
			final int ua = wAxis == 0 ? 1 : 0, va = wAxis == 2 ? 1 : 2;
			final int su = stride[ua], sv = stride[va], sw = stride[wAxis], du = len[ua], dv = len[va], dw = len[wAxis];
			final int base = lo[0] + nx * (lo[2] + nz * lo[1]);
			if (wPhase < 0) {
				// which cells count, a row of the region at a time (rows along x)
				for (int rows = len[1] * len[2]; wAt < rows && left > 0; wAt++, left -= 2L * len[0]) {
					int c = base + (wAt / len[2]) * layer + (wAt % len[2]) * nx;
					for (int x = 0; x < len[0]; x++, c++) {
						int unit = cell[c], r = unit < 0 ? -1 : poolOf(unit);
						room[c] = r >= 0 && (wAll ? rExact[r] == -2 : r == root) ? r : -1;
					}
				}
				if (wAt == len[1] * len[2]) {
					wPhase = 0;
					wAt = 0;
				}
			} else if (wPhase == 0) {
				// a row of a plane at a time
				for (int rows = dw * dv; wAt < rows && left > 0; wAt++, left -= 3L * du) {
					int v = wAt % dv, c = base + (wAt / dv) * sw + v * sv;
					for (int u = 0; u < du; u++, c += su) {
						int r = room[c];
						if (r < 0) queue[c] = 0;
						else if (u == 0 || v == 0) queue[c] = 1;
						else {
							int a = room[c - su] == r ? queue[c - su] : 0, b = room[c - sv] == r ? queue[c - sv] : 0, d = room[c - su - sv] == r ? queue[c - su - sv] : 0;
							queue[c] = 1 + Math.min(a, Math.min(b, d));
						}
					}
				}
				if (wAt == dw * dv) {
					wPhase = 1;
					wAt = 0;
				}
			} else {
				// a line along the axis at a time; a run ends where the pool changes
				for (int lines = dv * du; wAt < lines && left > 0; wAt++, left -= 3L * (dw + 1)) {
					int c = base + (wAt / du) * sv + (wAt % du) * su, sp = 0, cur = -1;
					for (int w = 0; w <= dw; w++, c += sw) {
						int r = w < dw ? room[c] : -1, h = r >= 0 ? queue[c] : 0, start = w;
						while (sp > 0 && (r != cur || stackHeight[sp - 1] >= h)) {
							sp--;
							int side = stackHeight[sp], face = side * Math.min(side, w - stackStart[sp]);
							if (face > rWide[cur]) rWide[cur] = face;
							start = stackStart[sp];
						}
						if (r != cur) {
							cur = r;
							start = w;
						}
						if (h > 0) {
							stackStart[sp] = start;
							stackHeight[sp++] = h;
						}
					}
				}
				if (wAt == dv * du) {
					wPhase = 0;
					wAt = 0;
					if (++wAxis == 3) {
						wAxis = -1;
						for (int q = wAll ? 0 : pos, end = wAll ? askN : pos + 1; q < end; q++) {
							rExact[ask[q]] = rWide[ask[q]];
							rWide[ask[q]] = 0;
						}
						pos = wAll ? askN : pos + 1;
					}
				}
			}
		}
		if (pos == askN) {
			rsub = 7;
			pos = 0;
		}
		return left;
	}

	/** Is the pool wide enough to stand apart across an opening of area t: does it contain a box whose smallest face is 1.5 t? */
	private boolean holds(int r, int t) {
		return 2 * rCert[r] >= 3 * t || 2 * rExact[r] >= 3 * t;
	}

	private void partner(int r, int other, int t) {
		int was = rPartner[r];
		if (was < 0 || t > rPartnerArea[r] || (t == rPartnerArea[r] && (rVol[other] > rVol[was] || (rVol[other] == rVol[was] && other < was)))) {
			rPartner[r] = other;
			rPartnerArea[r] = t;
		}
	}

	private void fail(int r) {
		if (rFails[r]) return;
		rFails[r] = true;
		if (failed == null || failedN == failed.length) failed = failed == null ? new int[16] : Arrays.copyOf(failed, failedN * 2);
		failed[failedN++] = r;
	}

	private long refineJudge(long left) {
		int i = pos;
		for (; i < betN && left > 0; i++, left -= 8) {
			if (grp[i] != i) continue;
			int t = grpArea[i];
			AircPortal p = portals.get(bet[i]);
			int ra = poolOf(p.a), rb = poolOf(p.b);
			partner(ra, rb, t);
			partner(rb, ra, t);
			if (t > NECK_MAX) {
				tooBig[tooBigN++] = i;
				continue;
			}
			if (!holds(ra, t)) fail(ra);
			if (!holds(rb, t)) fail(rb);
		}
		pos = i;
		if (i == betN) {
			rsub = 8;
			pos = 0;
			merges = 0;
		}
		return left;
	}

	private void rjoin(int a, int b) {
		a = rfind(a);
		b = rfind(b);
		if (a == b) return;
		int keep = Math.min(a, b), gone = Math.max(a, b);
		rp[gone] = keep;
		rVol[keep] += rVol[gone];
		// a box found in either is a box of both together
		rCert[keep] = Math.max(Math.max(rCert[keep], rCert[gone]), Math.max(rExact[keep], rExact[gone]));
		rExact[keep] = -1;
		int k = keep * 6, g = gone * 6;
		for (int q = 0; q < 3; q++) {
			rBounds[k + q] = Math.min(rBounds[k + q], rBounds[g + q]);
			rBounds[k + q + 3] = Math.max(rBounds[k + q + 3], rBounds[g + q + 3]);
		}
		merges++;
	}

	/** The joins this round's judgement calls for, all from the state the round began with. */
	private long refineJoin(long left) {
		int total = tooBigN + failedN;
		int i = pos;
		for (; i < total && left > 0; i++, left--) {
			if (i < tooBigN) {
				AircPortal p = portals.get(bet[tooBig[i]]);
				rjoin(unitRooms[p.a], unitRooms[p.b]);
			} else {
				int r = failed[i - tooBigN];
				rjoin(r, rPartner[r]);
			}
		}
		pos = i;
		if (i == total) {
			if (merges == 0 || ++rround == REFINE_ROUNDS) {
				refineEnd();
				return left;
			}
			rsub = 1;
			pos = 0;
		}
		return left;
	}

	/** The pools are final; putting the result together is a step of its own (it is one piece of work, linear in the units and portals). */
	private void refineEnd() {
		rsub = 9;
		yield = true;
	}

	private void finish() {
		// pools = the rooms, numbered in the order of their first unit
		int[] poolOfRoom = new int[rooms];
		Arrays.fill(poolOfRoom, -1);
		int[] unitPool = new int[units.size()];
		int pools = 0;
		for (int u = 0; u < unitPool.length; u++) {
			int r = rfind(unitRooms[u]);
			if (poolOfRoom[r] < 0) poolOfRoom[r] = pools++;
			unitPool[u] = poolOfRoom[r];
		}
		result = new AircTopology(grid, units.toArray(new AircBox[0]), portals.toArray(new AircPortal[0]), envelope.toArray(new AircBox[0]), cell, unitPool,
				solidCells, interiorCells);
		phase = P_DONE;
	}
}
