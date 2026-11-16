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
 * Pools (a pool has one water level and one air space): the interior is cut where it narrows, in two steps.
 *
 * First cut, by thickness. A box is as thick as its smallest face; every box holds a prism (a square across one axis, run along
 * it) just as thick, so the prisms stand for all boxes. They are taken the fattest first. A prism that holds no cell of a thicker
 * founder is a founder's: its cells, and founders of the same thickness that share a cell with it are one founder. What a
 * founder does not hold is a remainder, each cell labelled with the thickness of the fattest prism through it. So a room's own
 * box founds whatever fatter box a hole next to it has opened into its corner, and the cells of a hole hang together as one
 * remainder. Neither depends on the order of equal prisms, nor on which way the hull is turned.
 *
 * Second cut. The parts of the first that hang together (a founder; remainder cells of one thickness) are settled by thickness,
 * the fattest first: a founder is a pool, a remainder is given to the pool beside it that leaves the fewest openings that are no
 * necks, then the one it touches most. Then every opening between two pools is judged on its own: it stays only if it is a neck
 * (see {@link #NECK_MAX}), otherwise the two are one pool, round after round.
 *
 * Units: the cells of each pool merged greedily into boxes (x, then z, then y; ascending y, z, x), deterministic. Openings: per
 * unit face, the cells facing another unit or the exterior, merged into rectangles. Envelope: solid and interior cells merged
 * into boxes the same way. Top-level; no state outside the instance.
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
	/** Remainder cells are labelled with their thickness up to this (one and a half times NECK_MAX: wide enough beside any neck). */
	public static final int WIDTH_CAP = 96;
	/**
	 * The grid the job takes at most. While it runs it holds 14 bytes a cell; 8 bytes a row of cells; 8 bytes a prism of the first
	 * cut (a hull has a few thousand; at the worst, in noise, about one for every interior cell) and half a megabyte of counters
	 * for them; and for the second cut about 60 bytes a unit and 12 a face between two units.
	 */
	public static final int MAX_CELLS = 1 << 24;
	private static final short SOLID = 1, T1 = 2, T2 = 4, C3 = 8, UP = 16, DOWN = 32, EXT = 64, SEEN = 128, ENV = 256;
	private static final int UNASSIGNED = -3, VISITING = -2;

	private static final int P_INIT = 0, P_LINE_X = 1, P_LINE_Z = 2, P_LINE_Y = 3, P_SEED_UP = 4, P_FLOOD_UP = 5, P_SEED_DOWN = 6, P_FLOOD_DOWN = 7,
			P_GROW_X = 8, P_GROW_Z = 9, P_GROW_Y = 10, P_NOOKS = 11, P_CELLS = 12, P_PRISMS = 13, P_PAINT = 14, P_UNITS = 15, P_ENVELOPE = 16,
			P_PORTALS = 17, P_REFINE = 18, P_DONE = 19;
	/** First cut: the side of a square and the length of a run are counted up to these (they are kept in a byte each). */
	private static final int SIDE_CAP = 255, RUN_CAP = 255, MAX_THICK = SIDE_CAP * SIDE_CAP;
	/**
	 * First cut: a founder takes back the remainder cells of boxes less than this many times as thick as itself. Without a bound
	 * the two cells under a hatch (the remainder of the room's own fat boxes) go with the hatch to the room above; with a bound
	 * of one and a half a cabin loses its standing to a hole blown in beside it (measured: the card's 8.7).
	 */
	private static final int TAKE_BACK = 3;
	/**
	 * Second cut: at most this many rounds of joining (a join can call for the next: rooms along a hall that each become too open
	 * once the one before has joined; past the limit the pools are left finer than the rule, which the flow can live with). The
	 * rectangles between two pools are paired to find which hang together; more than OPENING_PARTS of them are taken as one opening.
	 */
	private static final int REFINE_ROUNDS = 64, OPENING_PARTS = 64;

	private final AircGrid grid;
	private final int nx, ny, nz, layer, n;
	// the lists as long as the grid: each made in a call of its own, when the job starts
	private short[] flag;
	private int[] cell;
	private int[] queue;
	/** The piece of the first cut each interior cell is in (-1: none yet); after the second cut, its pool. */
	private int[] room;
	/** The steps to the next cell along x, z, y; the axes are taken in this order. */
	private final int[] stepOf;
	// the first cut: the prisms found (the cell each is anchored at; its axis, side and run packed), their order, how many begin at
	// each thickness; the box in hand
	private int[] prismCell = new int[1024], prismDim = new int[1024], order;
	private int[] valueStart;
	/** The interior cells of each row (along x) that no piece has taken yet, and for each row the next one that still has some. */
	private int[] rowLeft, rowNext;
	private int prow;
	private boolean whole;
	private int prisms, pieces, sub;
	private int bx0, bx1, by0, by1, bz0, bz1, brow, pv, pown, pcore, untakenLeft;
	// the pieces of the first cut: 0 .. WIDTH_CAP are the remainder cells of that thickness, the ones after are the founders. Of
	// a founder: how thick, which founder it has grown into, its cells, the box round them, and a box all of whose cells are its
	private int[] pieceWidth = new int[128], pieceParent = new int[128], pieceCells = new int[128], pieceWhole = new int[128], pieceBox = new int[6 * 128], pieceCore = new int[6 * 128];
	private int joined;
	private int rooms;
	private boolean second;
	// the settling: the fragment of each unit; the fragments in the order they are settled; which are settled; what a fragment
	// touches; what lies between two pools already (a table by the pair)
	private int[] fragOf, sOrder, sAcc, sStamp, sNear = new int[16], sGroup = new int[16], sVal, sDoom, sBig, sFace, sPart = new int[2 * OPENING_PARTS], sPartRoot = new int[2 * OPENING_PARTS], sPartArea = new int[2 * OPENING_PARTS];
	private int[] sFirst;
	private boolean[] sDone;
	private long[] rKeyM, rKeyH, sKey;
	private int statsStage, sFragments, sCross, sAt, sFrom, sEnd, sPhase, settled;
	/** The piece of each unit; in the second cut, the candidate pool. */
	private int[] unitRooms = new int[64];
	private int phase, pos, head, tail, compStart, compFaces, round;
	private boolean yield;
	private int listing, betCount;
	private boolean wAll;
	// the second cut
	private int[] rp, rCert, rExact, rPartner, rBounds, rWide, bet, grp, grpArea, chainHead, chainNext, chainCount, ask, tooBig, failed;
	private long[] rVol, chainKey;
	private boolean[] rFails;
	private int betN, askN, tooBigN, failedN, rsub, rround, merges, chainAt, wAxis, wPhase, wAt;
	private int[] parts = new int[OPENING_PARTS], stackStart, stackHeight, adjStart, adjOther, adjArea;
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
		this.stepOf = new int[] {1, nx, layer};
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

	/** The candidate pools the second cut starts its judging with: what the first cut and the settling left (known when done). */
	public int firstCutPools() {
		return settled;
	}

	/** How many times the second cut joined two pools, and how many rounds it took (known when done). */
	public int secondCutJoins() {
		return joined;
	}

	public int secondCutRounds() {
		return rround;
	}

	/**
	 * Does about {@code budget} cells of work (a little over: a row, a box, the pairing of one opening's pieces are not cut in the
	 * middle); true when finished. Every stage is linear in the cells. A call that makes one of the job's lists does nothing else:
	 * the first four make the lists as long as the grid (what such a call takes is the JVM clearing the list, whatever the budget:
	 * the job belongs on a worker thread). Putting the result together at the end is one piece of work, linear in the units and
	 * portals, and has a call to itself.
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
				case P_PRISMS -> left = prisms(left);
				case P_PAINT -> left = paint(left);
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
		if (room == null) {
			if (flag == null) flag = new short[n];
			else if (cell == null) cell = new int[n];
			else if (queue == null) queue = new int[n];
			else room = new int[n];
			yield = true;
			return left;
		}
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

	// --- the interior cells, each with no pool yet; and which of their faces are open: the face two interior cells share ---

	private long cells(long left) {
		final int mask = SOLID | EXT;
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

	// --- first cut: the fattest boxes first. The thickness of an empty box is the area of its smallest face (the product of its two
	// shorter sides): a box cannot pass through a flat opening smaller than that. Every interior cell goes to a piece of the fattest
	// empty box that holds it: the boxes are found as square prisms (a square of side s kept open along a run of l cells is a box
	// whose smallest face is s * min(s, l), and every box holds such a prism of its own thickness around each of its cells), listed
	// by thickness, and each in turn, widened as far as it stays empty, takes the cells no fatter box has taken. So a piece never
	// reaches through a hole narrower than the box it is cut from, whatever lies beside the hole. ---

	/**
	 * The prisms along one axis (sub / 2: 0 x, 1 z, 2 y), two passes in memory order. Forward: queue[c] = the side of the largest
	 * open square across the axis with c at its far corner, and how many cells before c on its line along the axis have a bigger one.
	 * Backward: how many cells after c have one at least as big; and the prism is listed, unless a cell before c on the line stands
	 * for the same one, or a neighbour's bigger square holds it over the same run.
	 */
	private long prisms(long left) {
		if (rowNext == null) {
			// how many prisms there are of each thickness, and the rows' lists: each made in a call of its own
			if (valueStart == null) valueStart = new int[MAX_THICK + 1];
			else if (rowLeft == null) rowLeft = new int[ny * nz + 1];
			else rowNext = new int[ny * nz + 1];
			yield = true;
			return left;
		}
		if (sub == 6) return prismOrder(left);
		final int k = sub >> 1, sw = stepOf[k], su = k == 0 ? nx : 1, sv = k == 2 ? nx : layer;
		final int mask = SOLID | EXT;
		final int[] queue = this.queue;
		final short[] flag = this.flag;
		if ((sub & 1) == 0) {
			int c = pos, row = c / nx, rowEnd = (row + 1) * nx;
			final int stop = (int) Math.min(n, c + Math.max(1, left / 3));
			for (; c < stop; c++) {
				if (c == rowEnd) {
					row++;
					rowEnd += nx;
				}
				if ((flag[c] & mask) != 0) {
					queue[c] = 0;
					continue;
				}
				// (the first pass also counts the interior cells of each row)
				if (k == 0) rowLeft[row]++;
				int d = Math.min(queue[c - su] & 0xFF, Math.min(queue[c - sv] & 0xFF, queue[c - su - sv] & 0xFF)) + 1;
				if (d > SIDE_CAP) d = SIDE_CAP;
				int back = 0;
				for (int p = c - sw; back < RUN_CAP;) {
					int q = queue[p];
					if ((q & 0xFF) <= d) break;
					int j = ((q >>> 8) & 0xFF) + 1;
					back += j;
					p -= j * sw;
				}
				queue[c] = d | Math.min(back, RUN_CAP) << 8;
			}
			// (a cell costs about three: itself and the cells its run is found through, each of them passed over once by a later cell)
			left -= 3L * (c - pos);
			pos = c;
			if (c == n) {
				sub++;
				pos = n - 1;
			}
			return left;
		}
		int c = pos;
		final int stop = (int) Math.max(-1, c - Math.max(1, left / 3));
		for (; c > stop; c--) {
			int q = queue[c], d = q & 0xFF;
			if (d == 0) continue;
			if (prisms == prismCell.length) {
				// the list is made longer in a call of its own
				prismCell = Arrays.copyOf(prismCell, prisms * 2);
				prismDim = Arrays.copyOf(prismDim, prisms * 2);
				yield = true;
				break;
			}
			int fwd = 0;
			for (int p = c + sw; fwd < RUN_CAP;) {
				int r = queue[p];
				if ((r & 0xFF) < d) break;
				int j = ((r >>> 16) & 0xFF) + 1;
				fwd += j;
				p += j * sw;
			}
			if (fwd > RUN_CAP) fwd = RUN_CAP;
			queue[c] = q | fwd << 16;
			int back = (q >>> 8) & 0xFF;
			if (back < RUN_CAP && (queue[c - (back + 1) * sw] & 0xFF) == d) continue;
			if (held(queue[c + su], d, back, fwd) || held(queue[c + sv], d, back, fwd) || held(queue[c + su + sv], d, back, fwd)) continue;
			valueStart[d * Math.min(d, back + 1 + fwd)]++;
			prismCell[prisms] = c;
			prismDim[prisms++] = k | d << 2 | back << 10 | fwd << 18;
		}
		left -= 3L * (pos - c);
		pos = c;
		if (c < 0) {
			sub++;
			pos = 0;
		}
		return left;
	}

	/** Does the neighbour's square (its packed entry q) hold a prism of side d over the run back .. fwd? It is bigger over all of it. */
	private static boolean held(int q, int d, int back, int fwd) {
		return (q & 0xFF) > d && ((q >>> 16) & 0xFF) >= fwd && ((q >>> 8) & 0xFF) >= back;
	}

	/** How thick a prism is: the smallest face of the box it is, the side of its square times the shorter of side and run. */
	private static int prismValue(int dim) {
		int d = (dim >>> 2) & 0xFF;
		return d * Math.min(d, ((dim >>> 10) & 0xFF) + 1 + ((dim >>> 18) & 0xFF));
	}

	/** The prisms in the order of their thickness, the fattest first (among equals, as they were found). */
	private long prismOrder(long left) {
		if (order == null) {
			order = new int[prisms];
			// valueStart[v] = where the prisms of thickness v begin
			int at = 0;
			for (int v = MAX_THICK; v >= 0; v--) {
				int count = valueStart[v];
				valueStart[v] = at;
				at += count;
			}
			yield = true;
			return left;
		}
		int i = pos;
		for (; i < prisms && left > 0; i++, left--) order[valueStart[prismValue(prismDim[i])]++] = i;
		pos = i;
		if (i == prisms) {
			valueStart = null;
			sub = 0;
			next();
		}
		return left;
	}

	/** The cells of a row from c on that no box has taken yet: the first of them (a taken cell points on along its row). */
	private int untaken(int c) {
		int r = c;
		while (room[r] >= 0) r = queue[r];
		while (room[c] >= 0) {
			int t = queue[c];
			queue[c] = r;
			c = t;
		}
		return r;
	}

	private int pfind(int r) {
		while (pieceParent[r] != r) {
			pieceParent[r] = pieceParent[pieceParent[r]];
			r = pieceParent[r];
		}
		return r;
	}

	/** A new piece (the lists have room: the caller sees to that in a call of its own). */
	private int newPiece(int width) {
		int id = pieces++, o = id * 6;
		pieceWidth[id] = width;
		pieceParent[id] = id;
		pieceCells[id] = 0;
		pieceWhole[id] = 0;
		pieceBox[o] = pieceBox[o + 1] = pieceBox[o + 2] = Integer.MAX_VALUE;
		pieceBox[o + 3] = pieceBox[o + 4] = pieceBox[o + 5] = Integer.MIN_VALUE;
		Arrays.fill(pieceCore, o, o + 6, 0);
		return id;
	}

	/** The first row at or after r that still has cells nothing has taken (it may lie beyond the layer: the caller looks). */
	private int nextRow(int r) {
		int t = r;
		while (rowNext[t] != t) t = rowNext[t];
		while (rowNext[r] != r) {
			int u = rowNext[r];
			rowNext[r] = t;
			r = u;
		}
		return t;
	}

	/** Does the box in hand lie inside the own box of founder g? */
	private boolean inCore(int g) {
		int o = g * 6;
		return bx0 >= pieceCore[o] && by0 >= pieceCore[o + 1] && bz0 >= pieceCore[o + 2] && bx1 <= pieceCore[o + 3] && by1 <= pieceCore[o + 4] && bz1 <= pieceCore[o + 5];
	}

	/** The founder cell c belongs to, or -1. */
	private int founderAt(int c) {
		int r = room[c];
		return r > WIDTH_CAP ? pfind(r) : -1;
	}

	/**
	 * Each prism in turn, the fattest first. One that holds no cell of a thicker founder is a founder's: its cells become the
	 * founder's, also those lying about as the remainder of a box less than TAKE_BACK times as thick (a room's own box takes back
	 * the corner a hole's fatter box reached into; a doorway does not take cells from the room it leads to), and the founders of
	 * its own thickness that it reaches are one founder with it. Of any other prism the cells nothing has taken yet become remainder cells of its thickness; so do those of a
	 * prism one cell thick, which stands against no opening and never founds. Which founder a cell ends in, or which thickness of
	 * remainder, does not depend on the order of the prisms of one thickness, nor on which way the hull is turned.
	 *
	 * A founder keeps a box all of whose cells are its own (the whole of it while it is one box, as a room is): a prism of its
	 * thickness is only looked at outside that box, so the many equal prisms of one room cost its cells once, not once each.
	 */
	private long paint(long left) {
		if (sub == 4) {
			// the founders that grew into another are given its number: their cells lie in the box that was round them then
			while (left > 0) {
				if (pos == pieces) {
					order = null;
					prismCell = prismDim = rowLeft = rowNext = null;
					sub = 0;
					next();
					return left;
				}
				int g = pos, o = g * 6;
				if (pieceParent[g] == g) {
					pos++;
					left--;
					continue;
				}
				final int root = pfind(g), depth = pieceBox[o + 5] - pieceBox[o + 2], rows = (pieceBox[o + 4] - pieceBox[o + 1]) * depth, width = pieceBox[o + 3] - pieceBox[o];
				for (; brow < rows && left > 0; brow++) {
					int row = pieceBox[o] + nx * (pieceBox[o + 2] + brow % depth + nz * (pieceBox[o + 1] + brow / depth));
					for (int q = row; q < row + width; q++) if (room[q] == g) room[q] = root;
					left -= 1 + width;
				}
				if (brow < rows) return left;
				brow = 0;
				pos++;
			}
			return left;
		}
		if (pieces == 0) {
			for (int v = 0; v <= WIDTH_CAP; v++) newPiece(v);
			untakenLeft = interiorCells;
			for (int r = 0; r < ny * nz; r++) rowNext[r] = rowLeft[r] > 0 ? r : r + 1;
			rowNext[ny * nz] = ny * nz;
			yield = true;
			return left;
		}
		while (left > 0) {
			if (sub == 0) {
				if (pos == prisms) {
					sub = 4;
					pos = WIDTH_CAP + 1;
					brow = 0;
					yield = true;
					return left;
				}
				if (pieces == pieceWidth.length) {
					pieceWidth = Arrays.copyOf(pieceWidth, pieces * 2);
					pieceParent = Arrays.copyOf(pieceParent, pieces * 2);
					pieceCells = Arrays.copyOf(pieceCells, pieces * 2);
					pieceWhole = Arrays.copyOf(pieceWhole, pieces * 2);
					pieceBox = Arrays.copyOf(pieceBox, pieces * 12);
					pieceCore = Arrays.copyOf(pieceCore, pieces * 12);
					yield = true;
					return left;
				}
				int i = order[pos], c0 = prismCell[i], dim = prismDim[i];
				int k = dim & 3, d = (dim >>> 2) & 0xFF, back = (dim >>> 10) & 0xFF, fwd = (dim >>> 18) & 0xFF;
				int x = c0 % nx, t = c0 / nx, z = t % nz, y = t / nz;
				bx0 = x - (k == 0 ? back : d - 1);
				bx1 = x + (k == 0 ? fwd : 0) + 1;
				bz0 = z - (k == 1 ? back : d - 1);
				bz1 = z + (k == 1 ? fwd : 0) + 1;
				by0 = y - (k == 2 ? back : d - 1);
				by1 = y + (k == 2 ? fwd : 0) + 1;
				pv = prismValue(dim);
				pown = pcore = prow = -1;
				whole = true;
				brow = 0;
				left -= 2;
				if (pv <= 1) sub = 3;
				else {
					// two corners first: most prisms lie in a founder at least as thick
					int g0 = founderAt(c0), g1 = founderAt(bx0 + nx * (bz0 + nz * by0)), g2 = founderAt((bx0 + bx1) / 2 + nx * ((bz0 + bz1) / 2 + nz * ((by0 + by1) / 2)));
					int thick = g0 >= 0 && pieceWidth[g0] > pv ? g0 : g1 >= 0 && pieceWidth[g1] > pv ? g1 : g2 >= 0 && pieceWidth[g2] > pv ? g2 : -1;
					if (thick >= 0) {
						if (inCore(thick)) {
							// all of it lies in a thicker founder's own box: nothing left to take
							pos++;
							continue;
						}
						pcore = thick;
						sub = 3;
					}
					else {
						int g = g0 >= 0 ? g0 : g1;
						if (g >= 0) {
							if (inCore(g)) {
								// all of it is that founder's already
								pos++;
								continue;
							}
							pown = pcore = g;
						}
						sub = 1;
					}
				}
			}
			final int depth = bz1 - bz0, rows = (by1 - by0) * depth;
			int co = pcore * 6;
			if (sub == 1) {
				// any cell of a thicker founder? which founder of this thickness?
				boolean thicker = false;
				rowsLoop: for (; brow < rows && left > 0; brow++) {
					int rz = bz0 + brow % depth, ry = by0 + brow / depth, row = nx * (rz + nz * ry);
					int k0 = bx1, k1 = bx1;
					if (pcore >= 0 && ry >= pieceCore[co + 1] && ry < pieceCore[co + 4] && rz >= pieceCore[co + 2] && rz < pieceCore[co + 5]) {
						k0 = Math.max(bx0, Math.min(bx1, pieceCore[co]));
						k1 = Math.max(k0, Math.min(bx1, pieceCore[co + 3]));
					}
					for (int part = 0; part < 2; part++) {
						for (int q = row + (part == 0 ? bx0 : k1), to = row + (part == 0 ? k0 : bx1), seen = -1; q < to; q++) {
							int r = room[q];
							if (r <= WIDTH_CAP || r == seen) continue;
							seen = r;
							int g = pfind(r);
							if (pieceWidth[g] > pv) {
								thicker = true;
								pcore = g;
								break rowsLoop;
							}
							if (pown < 0) pown = g;
						}
					}
					left -= 1 + (k0 - bx0) + (bx1 - k1);
				}
				if (thicker) {
					sub = 3;
					brow = 0;
				} else if (brow == rows) {
					if (pown < 0) pown = newPiece(pv);
					sub = 2;
					brow = 0;
				} else return left;
			}
			if (sub == 2) {
				for (; brow < rows && left > 0; brow++) {
					int rz = bz0 + brow % depth, ry = by0 + brow / depth, row = nx * (rz + nz * ry);
					int k0 = bx1, k1 = bx1;
					if (pcore >= 0 && ry >= pieceCore[co + 1] && ry < pieceCore[co + 4] && rz >= pieceCore[co + 2] && rz < pieceCore[co + 5]) {
						k0 = Math.max(bx0, Math.min(bx1, pieceCore[co]));
						k1 = Math.max(k0, Math.min(bx1, pieceCore[co + 3]));
					}
					for (int part = 0; part < 2; part++) {
						for (int q = row + (part == 0 ? bx0 : k1), to = row + (part == 0 ? k0 : bx1); q < to; q++) {
							int r = room[q];
							if (r == pown) continue;
							if (r <= WIDTH_CAP) {
								if (r < 0) {
									queue[q] = q + 1;
									untakenLeft--;
									if (--rowLeft[rz + nz * ry] == 0) rowNext[rz + nz * ry] = rz + nz * ry + 1;
								} else if (r >= TAKE_BACK * pv) {
									// a remainder cell of a box TAKE_BACK times as thick as this one: it stays with that
									whole = false;
									continue;
								}
								room[q] = pown;
								pieceCells[pown]++;
							} else {
								int g = pfind(r);
								if (g != pown) {
									// two founders of one thickness that this prism reaches both: one founder
									pieceParent[g] = pown;
									pieceCells[pown] += pieceCells[g];
									pieceWhole[pown] |= pieceWhole[g];
									int o = pown * 6, h = g * 6;
									for (int e = 0; e < 3; e++) {
										pieceBox[o + e] = Math.min(pieceBox[o + e], pieceBox[h + e]);
										pieceBox[o + e + 3] = Math.max(pieceBox[o + e + 3], pieceBox[h + e + 3]);
									}
								}
							}
						}
					}
					left -= 1 + (k0 - bx0) + (bx1 - k1);
				}
				if (brow < rows) return left;
				// (with a whole prism its own, the founder holds a box that thick)
				if (whole) pieceWhole[pown] = 1;
				int o = pown * 6;
				pieceBox[o] = Math.min(pieceBox[o], bx0);
				pieceBox[o + 1] = Math.min(pieceBox[o + 1], by0);
				pieceBox[o + 2] = Math.min(pieceBox[o + 2], bz0);
				pieceBox[o + 3] = Math.max(pieceBox[o + 3], bx1);
				pieceBox[o + 4] = Math.max(pieceBox[o + 4], by1);
				pieceBox[o + 5] = Math.max(pieceBox[o + 5], bz1);
				long all = (long) (pieceBox[o + 3] - pieceBox[o]) * (pieceBox[o + 4] - pieceBox[o + 1]) * (pieceBox[o + 5] - pieceBox[o + 2]);
				long core = (long) (pieceCore[o + 3] - pieceCore[o]) * (pieceCore[o + 4] - pieceCore[o + 1]) * (pieceCore[o + 5] - pieceCore[o + 2]);
				if (pieceCells[pown] == all) System.arraycopy(pieceBox, o, pieceCore, o, 6);
				else if (whole && (long) (bx1 - bx0) * (by1 - by0) * depth > core) {
					// not one box any more: the largest box of its own known
					pieceCore[o] = bx0;
					pieceCore[o + 1] = by0;
					pieceCore[o + 2] = bz0;
					pieceCore[o + 3] = bx1;
					pieceCore[o + 4] = by1;
					pieceCore[o + 5] = bz1;
				}
				sub = 0;
				pos++;
				continue;
			}
			// the cells nothing has taken yet: remainder cells of this thickness (rows with none left are passed over)
			if (untakenLeft > 0) {
				final int label = Math.min(pv, WIDTH_CAP), layers = by1 - by0, cr = pcore * 6;
				for (; brow < layers && left > 0; brow++, left--) {
					final int base = nz * (by0 + brow), last = base + bz1;
					int r = prow >= 0 ? prow : nextRow(base + bz0);
					final boolean inY = pcore >= 0 && by0 + brow >= pieceCore[cr + 1] && by0 + brow < pieceCore[cr + 4];
					for (; r < last && left > 0; r = nextRow(r + 1), left--) {
						// (nothing is left to take inside the own box of the thicker founder)
						int k0 = bx1, k1 = bx1;
						if (inY && r - base >= pieceCore[cr + 2] && r - base < pieceCore[cr + 5]) {
							k0 = Math.max(bx0, Math.min(bx1, pieceCore[cr]));
							k1 = Math.max(k0, Math.min(bx1, pieceCore[cr + 3]));
						}
						for (int part = 0; part < 2; part++) {
							int start = nx * r + (part == 0 ? bx0 : k1), end = nx * r + (part == 0 ? k0 : bx1);
							if (start == end) continue;
							for (int q = untaken(start); q < end; q = untaken(q + 1)) {
								room[q] = label;
								queue[q] = q + 1;
								untakenLeft--;
								left--;
								if (--rowLeft[r] == 0) rowNext[r] = r + 1;
							}
						}
					}
					if (r < last) {
						prow = r;
						return left;
					}
					prow = -1;
				}
				if (brow < layers) return left;
			}
			sub = 0;
			pos++;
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
		if (i >= n) {
			next();
			if (second) next();
		}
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
			if (second) {
				finish();
				return left;
			}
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
				case 8 -> left = refineAdjacent(left);
				case 9 -> left = refinePartners(left);
				case 10 -> left = refineJoin(left);
				case 11 -> {
					if (joined == 0) finish();
					else rsub = 12;
				}
				default -> left = relabel(left);
			}
		}
		return left;
	}

	/** Each candidate pool's volume, bounds, and the largest smallest-face among its units (a box it certainly contains). */
	private long refineStats(long left) {
		if (statsStage != 0) return settle(left);
		int nu = units.size();
		if (listing < 11) {
			// the candidates are numbered afresh, in the order of their first unit: there are no more of them than units. Their lists
			// are as long as the units are many: each is made in a call of its own.
			switch (listing++) {
				case 0 -> rp = new int[nu];
				case 1 -> {
					rVol = new long[nu];
					rKeyM = new long[nu];
					rKeyH = new long[nu];
				}
				case 2 -> rCert = new int[nu];
				case 3 -> rExact = new int[nu];
				case 4 -> rPartner = new int[nu];
				case 5 -> {
				}
				case 6 -> rFails = new boolean[nu];
				case 7 -> rBounds = new int[nu * 6];
				case 8 -> rWide = new int[nu];
				case 9 -> adjStart = new int[nu + 2];
				default -> {
					int longest = Math.max(nx, Math.max(ny, nz)) + 1;
					stackStart = new int[longest];
					stackHeight = new int[longest];
				}
			}
			yield = true;
			return left;
		}
		int u = pos;
		for (; u < nu && left > 0; u++, left -= 4) {
			rp[u] = u;
			rExact[u] = -1;
			AircBox b = units.get(u);
			int dx = b.x1 - b.x0, dy = b.y1 - b.y0, dz = b.z1 - b.z0;
			int o = u * 6;
			rBounds[o] = b.x0;
			rBounds[o + 1] = b.y0;
			rBounds[o + 2] = b.z0;
			rBounds[o + 3] = b.x1;
			rBounds[o + 4] = b.y1;
			rBounds[o + 5] = b.z1;
			rVol[u] = (long) dx * dy * dz;
			long sx = 0, sz = 0, sy = 0;
			for (int q = b.x0; q < b.x1; q++) sx += (long) (2 * q + 1 - nx) * (2 * q + 1 - nx);
			for (int q = b.z0; q < b.z1; q++) sz += (long) (2 * q + 1 - nz) * (2 * q + 1 - nz);
			for (int q = b.y0; q < b.y1; q++) sy += q;
			rKeyM[u] = sx * dy * dz + sz * dx * dy;
			rKeyH[u] = sy * dx * dz;
			rCert[u] = Math.min(dx * dy, Math.min(dy * dz, dx * dz));
		}
		pos = u;
		if (u == nu) {
			statsStage = 1;
			pos = 0;
		}
		return left;
	}

	/** The order a fragment is settled in: by thickness, the fattest first, and of one thickness the founders before the remainders. */
	private int settleKey(int piece) {
		return 2 * (MAX_THICK - pieceWidth[piece]) + (piece > WIDTH_CAP ? 0 : 1);
	}

	private void addBetween(int a, int b, int area) {
		long key = a < b ? ((long) a << 32) | b : ((long) b << 32) | a;
		int mask = sKey.length - 1, h = (int) ((key * 0x9E3779B97F4A7C15L) >>> 40) & mask;
		while (sKey[h] != key && sKey[h] != -1) h = (h + 1) & mask;
		sKey[h] = key;
		sVal[h] += area;
		// more between the two than a neck may be: they will hardly stay two pools, and what is settled later reckons with one
		int t = sVal[h];
		if (t > NECK_MAX || 2 * Math.min(rCert[a], rCert[b]) < 3 * t) {
			a = dfind(a);
			b = dfind(b);
			if (a != b) sDoom[Math.max(a, b)] = Math.min(a, b);
		}
	}

	private int dfind(int r) {
		while (sDoom[r] != r) {
			sDoom[r] = sDoom[sDoom[r]];
			r = sDoom[r];
		}
		return r;
	}

	/** The area of the faces between pools a and b, as far as settled. */
	private int between(int a, int b) {
		long key = a < b ? ((long) a << 32) | b : ((long) b << 32) | a;
		int mask = sKey.length - 1, h = (int) ((key * 0x9E3779B97F4A7C15L) >>> 40) & mask;
		while (sKey[h] != key && sKey[h] != -1) h = (h + 1) & mask;
		return sKey[h] == key ? sVal[h] : 0;
	}

	/**
	 * The candidates of the second cut. The units of one piece of the first cut that touch are a fragment: a founder, or remainder
	 * cells of one thickness hanging together. The fragments are settled in the order of their thickness, the fattest first, and of
	 * one thickness the founders first. A founder is a pool, as wide as it is thick. A remainder is given to one of the pools it
	 * touches by then (all founded by boxes at least as thick): the one that leaves the fewest openings that are no necks (an
	 * opening left = the remainder's faces on another pool, with the faces already between the two), then the one it touches most
	 * (what is left open is the least), then the wider, the bigger. The remainders of one thickness do not touch one another, and
	 * all are decided from the state their thickness began with: the outcome does not depend on their order.
	 */
	private long settle(long left) {
		final int nu = units.size(), np = portals.size();
		switch (statsStage) {
			case 1 -> {
				int i = pos;
				for (; i < np && left > 0; i++, left -= 4) {
					AircPortal p = portals.get(i);
					if (p.a >= 0 && p.b >= 0 && unitRooms[p.a] == unitRooms[p.b]) rjoin(p.a, p.b);
				}
				pos = i;
				if (i == np) {
					statsStage = 2;
					listing = 0;
				}
			}
			case 2 -> {
				// lists as long as the units are many: each made in a call of its own
				switch (listing++) {
					case 0 -> fragOf = new int[nu];
					case 1 -> sDone = new boolean[nu];
					case 2 -> sAcc = new int[nu];
					case 3 -> sStamp = new int[nu];
					case 4 -> sFirst = new int[2 * (MAX_THICK + 1) + 2];
					case 5 -> sDoom = new int[nu];
					case 6 -> sBig = new int[nu];
					default -> {
						Arrays.fill(adjStart, 0);
						sFragments = sCross = 0;
						statsStage = 3;
						listing = 0;
						pos = 0;
					}
				}
				yield = true;
			}
			case 3 -> {
				// the fragment of every unit; how many fragments settle at each place in the order
				int u = pos;
				for (; u < nu && left > 0; u++, left -= 2) {
					int f = rfind(u);
					sDoom[u] = u;
					fragOf[u] = f;
					if (f == u) {
						sFirst[settleKey(unitRooms[u]) + 2]++;
						sFragments++;
					}
				}
				pos = u;
				if (u == nu) {
					for (int q = 0; q + 2 < sFirst.length; q++) sFirst[q + 2] += sFirst[q + 1];
					sOrder = new int[sFragments];
					statsStage = 4;
					pos = 0;
					yield = true;
				}
			}
			case 4 -> {
				int u = pos;
				for (; u < nu && left > 0; u++, left--) if (fragOf[u] == u) sOrder[sFirst[settleKey(unitRooms[u]) + 1]++] = u;
				pos = u;
				if (u == nu) {
					statsStage = 5;
					pos = 0;
				}
			}
			case 5 -> {
				// the faces between two fragments, counted, then listed for each of the two
				int i = pos;
				for (; i < np && left > 0; i++, left -= 2) {
					AircPortal p = portals.get(i);
					if (p.a < 0 || p.b < 0 || fragOf[p.a] == fragOf[p.b]) continue;
					adjStart[fragOf[p.a] + 2]++;
					adjStart[fragOf[p.b] + 2]++;
					sCross++;
				}
				pos = i;
				if (i == np) {
					statsStage = 6;
					listing = 0;
				}
			}
			case 6 -> {
				int size = Integer.highestOneBit(2 * sCross + 2) << 1;
				switch (listing++) {
					case 0 -> {
						for (int r = 0; r < nu; r++) adjStart[r + 2] += adjStart[r + 1];
					}
					case 1 -> adjOther = new int[2 * sCross];
					case 2 -> adjArea = new int[2 * sCross];
					case 5 -> sFace = new int[2 * sCross];
					case 3 -> {
						sKey = new long[size];
						Arrays.fill(sKey, -1);
					}
					case 4 -> sVal = new int[size];
					default -> {
						statsStage = 7;
						listing = 0;
						pos = 0;
					}
				}
				yield = true;
			}
			case 7 -> {
				int i = pos;
				for (; i < np && left > 0; i++, left -= 2) {
					AircPortal p = portals.get(i);
					if (p.a < 0 || p.b < 0 || fragOf[p.a] == fragOf[p.b]) continue;
					int e = adjStart[fragOf[p.a] + 1]++;
					adjOther[e] = p.b;
					adjArea[e] = p.area();
					sFace[e] = i;
					e = adjStart[fragOf[p.b] + 1]++;
					adjOther[e] = p.a;
					adjArea[e] = p.area();
					sFace[e] = i;
				}
				pos = i;
				if (i == np) {
					statsStage = 8;
					sAt = sPhase = 0;
				}
			}
			case 8 -> left = settleFragments(left);
			default -> {
				// every unit stands for itself from here on; its candidate pool is found through rp
				int u = pos;
				if (u == 0) settled = 0;
				for (; u < nu && left > 0; u++, left--) {
					unitRooms[u] = u;
					if (rp[u] == u) settled++;
				}
				pos = u;
				if (u == nu) {
					fragOf = sOrder = sAcc = sStamp = sVal = sFirst = sDoom = sBig = sFace = null;
					sDone = null;
					sKey = null;
					statsStage = 0;
					rooms = nu;
					rround = 0;
					rsub = 1;
					pos = 0;
					listing = 0;
				}
			}
		}
		return left;
	}

	private long settleFragments(long left) {
		while (left > 0) {
			if (sPhase == 0) {
				if (sAt == sFragments) {
					statsStage = 9;
					pos = 0;
					return left;
				}
				// the fragments of one place in the order: sFirst holds where the next place begins
				int piece = unitRooms[sOrder[sAt]];
				sFrom = sAt;
				sEnd = sFirst[settleKey(piece) + 1];
				sPhase = piece > WIDTH_CAP ? 1 : 2;
			}
			if (sPhase == 1) {
				// founders: pools from the start
				for (; sAt < sEnd && left > 0; sAt++, left -= 2) {
					int f = sOrder[sAt];
					if (pieceWhole[unitRooms[f]] != 0) rCert[f] = Math.max(rCert[f], pieceWidth[unitRooms[f]]);
					for (int e = adjStart[f]; e < adjStart[f + 1]; e++, left--) {
						int r = rfind(adjOther[e]);
						if (sDone[r]) addBetween(f, r, adjArea[e]);
					}
					sDone[f] = true;
				}
				if (sAt == sEnd) sPhase = 0;
			} else if (sPhase == 2) {
				// remainders: each chooses, from the state the thickness began with
				for (; sAt < sEnd && left > 0; sAt++) {
					int f = sOrder[sAt], count = 0;
					for (int e = adjStart[f]; e < adjStart[f + 1]; e++) {
						int r = rfind(adjOther[e]);
						if (!sDone[r]) continue;
						if (sStamp[r] != sAt + 1) {
							sStamp[r] = sAt + 1;
							sAcc[r] = 0;
							if (count == sNear.length) sNear = Arrays.copyOf(sNear, count * 2);
							sNear[count++] = r;
						}
						sAcc[r] += adjArea[e];
					}
					// the opening the remainder would leave towards a pool: its faces on that pool that hang together, the largest
					// such lot (two holes into one space are two openings); all of them where there are too many to pair up
					final int from = adjStart[f], deg = adjStart[f + 1] - from;
					for (int i = 0; i < count; i++) sBig[sNear[i]] = sAcc[sNear[i]];
					if (count > 1 && deg <= sPart.length) {
						for (int i = 0; i < deg; i++) {
							sPart[i] = i;
							sPartArea[i] = 0;
							int r = rfind(adjOther[from + i]);
							sPartRoot[i] = sDone[r] ? r : -1;
						}
						for (int i = 0; i < deg; i++) {
							if (sPartRoot[i] < 0) continue;
							for (int j = i + 1; j < deg; j++) {
								if (sPartRoot[j] != sPartRoot[i]) continue;
								int a = i, b = j;
								while (sPart[a] != a) a = sPart[a];
								while (sPart[b] != b) b = sPart[b];
								if (a != b && touching(portals.get(sFace[from + i]), portals.get(sFace[from + j]))) sPart[Math.max(a, b)] = Math.min(a, b);
							}
						}
						for (int i = 0; i < count; i++) sBig[sNear[i]] = 0;
						for (int i = 0; i < deg; i++) {
							if (sPartRoot[i] < 0) continue;
							int a = i;
							while (sPart[a] != a) a = sPart[a];
							sPartArea[a] += adjArea[from + i];
							if (sPartArea[a] > sBig[sPartRoot[i]]) sBig[sPartRoot[i]] = sPartArea[a];
						}
						left -= (long) deg * deg;
					}
					// pools with more between them than a neck may be are reckoned as one
					if (count > sGroup.length) sGroup = new int[sNear.length];
					for (int i = 0; i < count; i++) sGroup[i] = dfind(sNear[i]);
					int best = -1, bestBad = 0, bestTouch = 0;
					for (int i = 0; i < count; i++) {
						int x = sNear[i], gx = sGroup[i], bad = 0, wx = rCert[f], touch = 0;
						for (int j = 0; j < count; j++) if (sGroup[j] == gx) {
							wx = Math.max(wx, rCert[sNear[j]]);
							touch += sAcc[sNear[j]];
						}
						for (int j = 0; j < count; j++) {
							int gy = sGroup[j];
							if (gy == gx) continue;
							boolean first = true;
							for (int q = 0; q < j && first; q++) first = sGroup[q] != gy;
							if (!first) continue;
							// what would lie between the two once the remainder is x's
							int t = 0, wy = 0;
							for (int q = j; q < count; q++) if (sGroup[q] == gy) {
								t += sBig[sNear[q]];
								wy = Math.max(wy, rCert[sNear[q]]);
								for (int e = 0; e < count; e++) if (sGroup[e] == gx) t += between(sNear[e], sNear[q]);
							}
							if (t > NECK_MAX || 2 * Math.min(wx, wy) < 3 * t) bad++;
						}
						boolean better;
						if (best < 0) better = true;
						else if (bad != bestBad) better = bad < bestBad;
						else if (touch != bestTouch) better = touch > bestTouch;
						else if (sAcc[x] != sAcc[best]) better = sAcc[x] > sAcc[best];
						else better = larger(x, best);
						if (better) {
							best = x;
							bestBad = bad;
							bestTouch = touch;
						}
					}
					rPartner[f] = best;
					left -= 2 + (adjStart[f + 1] - adjStart[f]) + 2L * count * count * count;
				}
				if (sAt == sEnd) {
					sAt = sFrom;
					sPhase = 3;
				}
			} else {
				// ... and all of them are joined
				for (; sAt < sEnd && left > 0; sAt++, left -= 2) {
					int f = sOrder[sAt], x = rPartner[f];
					if (x < 0) {
						// nothing settled beside it: a pool of its own
						sDone[f] = true;
						continue;
					}
					for (int e = adjStart[f]; e < adjStart[f + 1]; e++, left--) {
						int r = rfind(adjOther[e]);
						if (sDone[r] && r != x) addBetween(x, r, adjArea[e]);
					}
					absorb(f, x);
				}
				if (sAt == sEnd) sPhase = 0;
			}
		}
		return left;
	}

	/** Of two pools the wider, then the bigger, then by where they lie (the same whichever way the hull is turned), then the one numbered first. */
	private boolean larger(int x, int y) {
		if (widthOf(x) != widthOf(y)) return widthOf(x) > widthOf(y);
		if (rVol[x] != rVol[y]) return rVol[x] > rVol[y];
		if (rKeyM[x] != rKeyM[y]) return rKeyM[x] < rKeyM[y];
		if (rKeyH[x] != rKeyH[y]) return rKeyH[x] < rKeyH[y];
		return x < y;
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
		if (listing < 12) {
			int size = Integer.highestOneBit(betCount * 2 + 2) << 1;
			switch (listing++) {
				case 1 -> bet = bet != null && bet.length >= betCount ? bet : new int[betCount];
				case 2 -> grp = grp != null && grp.length >= betCount ? grp : new int[betCount];
				case 3 -> grpArea = grpArea != null && grpArea.length >= betCount ? grpArea : new int[betCount];
				case 4 -> chainNext = chainNext != null && chainNext.length >= betCount ? chainNext : new int[betCount];
				case 5 -> tooBig = tooBig != null && tooBig.length >= betCount ? tooBig : new int[betCount];
				case 9 -> adjOther = adjOther != null && adjOther.length >= 2 * betCount ? adjOther : new int[2 * betCount];
				case 10 -> adjArea = adjArea != null && adjArea.length >= 2 * betCount ? adjArea : new int[2 * betCount];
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
					Arrays.fill(adjStart, 0, rooms + 2, 0);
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
			adjStart[ra + 2]++;
			adjStart[rb + 2]++;
			if (t > NECK_MAX) {
				tooBig[tooBigN++] = i;
				continue;
			}
			if (!holds(ra, t)) fail(ra);
			if (!holds(rb, t)) fail(rb);
		}
		pos = i;
		if (i == betN) {
			// adjStart[r + 1] = where pool r's openings begin (it moves up as they are put in, and ends where r + 1's begin)
			for (int r = 0; r < rooms; r++) adjStart[r + 2] += adjStart[r + 1];
			rsub = 8;
			pos = 0;
			merges = 0;
		}
		return left;
	}

	/** The openings of each pool, listed: the pool across each and its area. */
	private long refineAdjacent(long left) {
		int i = pos;
		for (; i < betN && left > 0; i++, left -= 4) {
			if (grp[i] != i) continue;
			AircPortal p = portals.get(bet[i]);
			int ra = poolOf(p.a), rb = poolOf(p.b), t = grpArea[i];
			int s = adjStart[ra + 1]++;
			adjOther[s] = rb;
			adjArea[s] = t;
			s = adjStart[rb + 1]++;
			adjOther[s] = ra;
			adjArea[s] = t;
		}
		pos = i;
		if (i == betN) {
			rsub = 9;
			pos = 0;
		}
		return left;
	}

	/** The widest box known in pool r. */
	private int widthOf(int r) {
		return Math.max(rCert[r], rExact[r]);
	}

	/**
	 * Which pool a pool that does not stand is joined to. Of the pools across its openings: first one that leaves necks behind
	 * (joined to it, every other opening of this pool would be a neck: that pool and the one across are both wide enough for it);
	 * then the one across the largest opening; then the wider, the bigger, the one numbered first.
	 */
	private long refinePartners(long left) {
		int i = pos;
		for (; i < failedN && left > 0; i++) {
			int r = failed[i], from = adjStart[r], to = adjStart[r + 1];
			int best = -1, bestArea = 0;
			boolean bestClean = false;
			for (int e = from; e < to; e++) {
				int x = adjOther[e], t = adjArea[e];
				boolean clean = true;
				for (int f = from; f < to && clean; f++) {
					int y = adjOther[f], ty = adjArea[f];
					if (y != x && (ty > NECK_MAX || !holds(x, ty) || !holds(y, ty))) clean = false;
				}
				boolean better;
				if (best < 0) better = true;
				else if (clean != bestClean) better = clean;
				else if (t != bestArea) better = t > bestArea;
				else if (x == best) better = false;
				else better = larger(x, best);
				if (better) {
					best = x;
					bestArea = t;
					bestClean = clean;
				}
			}
			rPartner[r] = best;
			left -= 2 + (long) (to - from) * (to - from);
		}
		pos = i;
		if (i == failedN) {
			rsub = 10;
			pos = 0;
		}
		return left;
	}

	/** Candidate f becomes part of pool x, which stays the one that stands for both. */
	private void absorb(int f, int x) {
		rp[f] = x;
		rVol[x] += rVol[f];
		rKeyM[x] += rKeyM[f];
		rKeyH[x] += rKeyH[f];
		rCert[x] = Math.max(rCert[x], rCert[f]);
		int k = x * 6, g = f * 6;
		for (int q = 0; q < 3; q++) {
			rBounds[k + q] = Math.min(rBounds[k + q], rBounds[g + q]);
			rBounds[k + q + 3] = Math.max(rBounds[k + q + 3], rBounds[g + q + 3]);
		}
		joined++;
	}

	private void rjoin(int a, int b) {
		a = rfind(a);
		b = rfind(b);
		if (a == b) return;
		int keep = Math.min(a, b), gone = Math.max(a, b);
		rp[gone] = keep;
		rVol[keep] += rVol[gone];
		rKeyM[keep] += rKeyM[gone];
		rKeyH[keep] += rKeyH[gone];
		// a box found in either is a box of both together
		rCert[keep] = Math.max(Math.max(rCert[keep], rCert[gone]), Math.max(rExact[keep], rExact[gone]));
		rExact[keep] = -1;
		int k = keep * 6, g = gone * 6;
		for (int q = 0; q < 3; q++) {
			rBounds[k + q] = Math.min(rBounds[k + q], rBounds[g + q]);
			rBounds[k + q + 3] = Math.max(rBounds[k + q + 3], rBounds[g + q + 3]);
		}
		merges++;
		joined++;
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
		rsub = 11;
		yield = true;
	}

	/**
	 * The second cut joined candidates: every interior cell is given its pool, and the units and the openings between them are made
	 * again, a pool at a time (fewer and bigger boxes than the pieces gave).
	 */
	private long relabel(long left) {
		int c = pos;
		for (; c < n && left > 0; c++, left--) {
			int unit = cell[c];
			if (unit < 0) continue;
			room[c] = rfind(unitRooms[unit]);
			cell[c] = UNASSIGNED;
		}
		pos = c;
		if (c == n) {
			units.clear();
			portals.clear();
			second = true;
			phase = P_UNITS;
			pos = 0;
			yield = true;
		}
		return left;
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
