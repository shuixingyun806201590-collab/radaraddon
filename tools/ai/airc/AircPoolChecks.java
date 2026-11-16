import com.yourname.radaraddon.airc.AircGrid;
import com.yourname.radaraddon.airc.AircPortal;
import com.yourname.radaraddon.airc.AircSegmenter;
import com.yourname.radaraddon.airc.AircTopology;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Random;

/**
 * AIRC-1 r5, the pools (card 4.4 g5 - g12): floor plans with a known answer, the neck rule at its thresholds, rooms that must stay
 * whole, the same hull in eight orientations, an independent brute-force check of every opening of the result, work that stays
 * linear on awkward geometry, doorways at the ends of walls and battle damage. Run from AircCoreChecks.
 */
final class AircPoolChecks {
	static final int P = AircGrid.PAD;

	/** A block model without the margin: solid cells, and the cells of its doorways (the known openings). */
	static final class Model {
		final int X, Y, Z;
		final boolean[] solid, door;

		Model(int X, int Y, int Z) {
			this.X = X;
			this.Y = Y;
			this.Z = Z;
			solid = new boolean[X * Y * Z];
			door = new boolean[X * Y * Z];
			Arrays.fill(solid, true);
		}

		int i(int x, int y, int z) {
			return x + X * (z + Z * y);
		}

		Model fill(int x0, int y0, int z0, int x1, int y1, int z1, boolean s, boolean d) {
			for (int y = y0; y < y1; y++) for (int z = z0; z < z1; z++) for (int x = x0; x < x1; x++) {
				solid[i(x, y, z)] = s;
				door[i(x, y, z)] = d;
			}
			return this;
		}

		Model carve(int x0, int y0, int z0, int x1, int y1, int z1) {
			return fill(x0, y0, z0, x1, y1, z1, false, false);
		}

		Model wall(int x0, int y0, int z0, int x1, int y1, int z1) {
			return fill(x0, y0, z0, x1, y1, z1, true, false);
		}

		Model door(int x0, int y0, int z0, int x1, int y1, int z1) {
			return fill(x0, y0, z0, x1, y1, z1, false, true);
		}

		AircGrid grid() {
			AircGrid g = AircGrid.ofBounds(0, 0, 0, X - 1, Y - 1, Z - 1);
			for (int y = 0; y < Y; y++) for (int z = 0; z < Z; z++) for (int x = 0; x < X; x++) if (solid[i(x, y, z)]) g.setBlock(x, y, z, true);
			return g;
		}

		/** The pool of every cell: -1 exterior, -2 solid. */
		int[] pools(AircTopology t) {
			int[] p = new int[X * Y * Z];
			for (int y = 0; y < Y; y++) for (int z = 0; z < Z; z++) for (int x = 0; x < X; x++) {
				int u = t.unitAt(x + P, y + P, z + P);
				p[i(x, y, z)] = u < 0 ? u : t.unitPool[u];
			}
			return p;
		}

		int[] neighbours(int c) {
			int x = c % X, tt = c / X, z = tt % Z, y = tt / Z;
			return new int[]{x > 0 ? c - 1 : -1, x < X - 1 ? c + 1 : -1, z > 0 ? c - X : -1, z < Z - 1 ? c + X : -1, y > 0 ? c - X * Z : -1, y < Y - 1 ? c + X * Z : -1};
		}

		/** The same model turned about the vertical: quarter turns, and mirrored in x first when asked. */
		Model turned(int quarters, boolean mirror) {
			Model m = this;
			if (mirror) {
				Model o = new Model(X, Y, Z);
				for (int y = 0; y < Y; y++) for (int z = 0; z < Z; z++) for (int x = 0; x < X; x++) {
					o.solid[o.i(X - 1 - x, y, z)] = solid[i(x, y, z)];
					o.door[o.i(X - 1 - x, y, z)] = door[i(x, y, z)];
				}
				m = o;
			}
			for (int q = 0; q < quarters; q++) {
				Model o = new Model(m.Z, m.Y, m.X);
				for (int y = 0; y < m.Y; y++) for (int z = 0; z < m.Z; z++) for (int x = 0; x < m.X; x++) {
					o.solid[o.i(m.Z - 1 - z, y, x)] = m.solid[m.i(x, y, z)];
					o.door[o.i(m.Z - 1 - z, y, x)] = m.door[m.i(x, y, z)];
				}
				m = o;
			}
			return m;
		}
	}

	/** The rooms the doorways tell apart: the interior without the doorway cells, by flood. {rooms, rooms in several pools, pools over several rooms}. */
	static int[] judge(Model m, int[] pool) {
		int n = pool.length;
		int[] room = new int[n], stack = new int[n];
		Arrays.fill(room, -1);
		int rooms = 0;
		for (int s = 0; s < n; s++) {
			if (pool[s] < 0 || m.door[s] || room[s] >= 0) continue;
			int sp = 0;
			stack[sp++] = s;
			room[s] = rooms;
			while (sp > 0) for (int j : m.neighbours(stack[--sp])) if (j >= 0 && pool[j] >= 0 && !m.door[j] && room[j] < 0) {
				room[j] = rooms;
				stack[sp++] = j;
			}
			rooms++;
		}
		HashMap<Integer, Integer> poolOfRoom = new HashMap<>(), roomOfPool = new HashMap<>();
		boolean[] splitRoom = new boolean[rooms];
		HashMap<Integer, Boolean> mergedPool = new HashMap<>();
		for (int c = 0; c < n; c++) {
			if (room[c] < 0) continue;
			Integer q = poolOfRoom.putIfAbsent(room[c], pool[c]), r = roomOfPool.putIfAbsent(pool[c], room[c]);
			if (q != null && q != pool[c]) splitRoom[room[c]] = true;
			if (r != null && r != room[c]) mergedPool.put(pool[c], true);
		}
		int split = 0;
		for (boolean b : splitRoom) if (b) split++;
		return new int[]{rooms, split, mergedPool.size()};
	}

	/**
	 * The openings between pools, found from the cells alone: the cell faces between two pools, grouped where they share an edge (in a
	 * plane or round a corner) and lie between the same two pools. Each {pool, pool, area}.
	 */
	static List<int[]> openings(Model m, int[] pool) {
		int[] step = {1, m.X * m.Z, m.X};
		HashMap<Integer, Integer> index = new HashMap<>();
		ArrayList<int[]> faces = new ArrayList<>();
		for (int c = 0; c < pool.length; c++) {
			if (pool[c] < 0) continue;
			int[] nb = m.neighbours(c);
			for (int a = 0; a < 3; a++) {
				int o = nb[a == 0 ? 1 : a == 1 ? 5 : 3];
				if (o < 0 || pool[o] < 0 || pool[o] == pool[c]) continue;
				index.put(c * 3 + a, faces.size());
				faces.add(new int[]{c, a, Math.min(pool[c], pool[o]), Math.max(pool[c], pool[o])});
			}
		}
		int[] parent = new int[faces.size()];
		for (int i = 0; i < parent.length; i++) parent[i] = i;
		for (int i = 0; i < parent.length; i++) {
			int[] f = faces.get(i);
			int c = f[0], a = f[1];
			for (int b = 0; b < 3; b++) {
				if (b == a) continue;
				// across each of the two edges that lie along the third axis: the face beside it in the plane, and the two round the corner
				int[] near = {(c + step[b]) * 3 + a, (c - step[b]) * 3 + a, c * 3 + b, (c + step[a]) * 3 + b, (c - step[b]) * 3 + b, (c + step[a] - step[b]) * 3 + b};
				for (int key : near) {
					Integer j = index.get(key);
					if (j == null) continue;
					int[] g = faces.get(j);
					if (g[2] != f[2] || g[3] != f[3]) continue;
					// the two cells must really be neighbours (no wrap round the model's edge)
					int d = Math.abs(g[0] % m.X - c % m.X) + Math.abs(g[0] / m.X % m.Z - c / m.X % m.Z) + Math.abs(g[0] / (m.X * m.Z) - c / (m.X * m.Z));
					if (d > 2) continue;
					int ra = i, rb = j;
					while (parent[ra] != ra) ra = parent[ra];
					while (parent[rb] != rb) rb = parent[rb];
					if (ra != rb) parent[rb] = ra;
				}
			}
		}
		HashMap<Integer, int[]> byRoot = new HashMap<>();
		for (int i = 0; i < parent.length; i++) {
			int r = i;
			while (parent[r] != r) r = parent[r];
			int[] f = faces.get(i);
			byRoot.computeIfAbsent(r, k -> new int[]{f[2], f[3], 0})[2]++;
		}
		return new ArrayList<>(byRoot.values());
	}

	static int[] areas(List<int[]> openings) {
		int[] a = new int[openings.size()];
		for (int i = 0; i < a.length; i++) a[i] = openings.get(i)[2];
		Arrays.sort(a);
		return a;
	}

	/** The largest smallest-face of any box of the pool's cells, by trying every pair of y and z ranges and the runs along x. */
	static int widest(Model m, int[] pool, int q) {
		int best = 0;
		boolean[] ok = new boolean[m.X];
		for (int y0 = 0; y0 < m.Y; y0++) for (int z0 = 0; z0 < m.Z; z0++) {
			if (!anyIn(m, pool, q, y0, z0)) continue;
			for (int y1 = y0 + 1; y1 <= m.Y; y1++) {
				Arrays.fill(ok, true);
				for (int z1 = z0 + 1; z1 <= m.Z; z1++) {
					boolean any = false;
					// the columns still whole after adding row z1 - 1 for every y of the range
					for (int x = 0; x < m.X; x++) {
						if (!ok[x]) continue;
						for (int y = y0; y < y1 && ok[x]; y++) ok[x] = pool[m.i(x, y, z1 - 1)] == q;
						any |= ok[x];
					}
					if (!any) break;
					int run = 0, dy = y1 - y0, dz = z1 - z0;
					for (int x = 0; x <= m.X; x++) {
						if (x < m.X && ok[x]) run++;
						else {
							if (run > 0) best = Math.max(best, Math.min(run * dy, Math.min(dy * dz, run * dz)));
							run = 0;
						}
					}
				}
			}
		}
		return best;
	}

	static boolean anyIn(Model m, int[] pool, int q, int y, int z) {
		for (int x = 0; x < m.X; x++) if (pool[m.i(x, y, z)] == q) return true;
		return false;
	}

	/** Every opening between two pools of the result is a neck by the card's rule, checked without the production code's own working. */
	static String necksOnly(Model m, int[] pool) {
		HashMap<Integer, Integer> width = new HashMap<>();
		for (int[] o : openings(m, pool)) {
			if (o[2] > AircSegmenter.NECK_MAX) return "an opening of " + o[2] + " cells is left between two pools";
			for (int side = 0; side < 2; side++) {
				int w = width.computeIfAbsent(o[side], q -> widest(m, pool, q));
				if (2 * w < 3 * o[2]) return "an opening of " + o[2] + " cells is left into a pool whose widest box has a face of " + w;
			}
		}
		return null;
	}

	static int interPoolArea(AircTopology t) {
		int a = 0;
		for (AircPortal p : t.portals) if (!t.internal(p) && !p.exterior()) a += p.area();
		return a;
	}

	static final ArrayList<Model> seen = new ArrayList<>();

	/** One scenario: the number of pools and the sorted areas of the openings between them. */
	static AircTopology expect(String name, Model m, int pools, int... openingAreas) {
		AircTopology t = AircSegmenter.run(m.grid());
		int[] pool = m.pools(t);
		int[] got = areas(openings(m, pool));
		int[] want = openingAreas.clone();
		Arrays.sort(want);
		int[] j = judge(m, pool);
		boolean ok = t.pools() == pools && Arrays.equals(got, want) && j[2] == 0;
		if (!ok) System.out.println("INFO " + name + ": pools " + t.pools() + " openings " + Arrays.toString(got) + " pools over two rooms " + j[2]);
		AircCoreChecks.check(ok, "4.4g5 " + name + ": " + pools + " pool" + (pools == 1 ? "" : "s") + ", openings " + Arrays.toString(want));
		seen.add(m);
		return t;
	}

	static int poolAt(Model m, AircTopology t, int x, int y, int z) {
		int u = t.unitAt(x + P, y + P, z + P);
		return u < 0 ? u : t.unitPool[u];
	}

	/** The finished job itself (for what it tells of its two cuts). */
	static AircSegmenter segment(Model m) {
		AircSegmenter s = new AircSegmenter(m.grid());
		while (!s.step(Long.MAX_VALUE)) {
			// some stages end a call early
		}
		return s;
	}

	static void run() {
		scenarios();
		// ship A's rooms are wider than the widths are counted to: they are put together by the faces of the full width
		AircSegmenter ship = new AircSegmenter(AircTestShips.ship(300, 40, 50, 12).grid);
		while (!ship.step(Long.MAX_VALUE)) {
			// some stages end a call early
		}
		// (r6: the first cut no longer gives pools by itself. What it and the settling leave are candidates; the judging of the
		// openings joins the ones that do not stand, and what is left are the pools)
		AircCoreChecks.check(ship.result().pools() == 53 && ship.firstCutPools() - ship.secondCutJoins() == ship.result().pools() && ship.secondCutRounds() <= 3,
				"4.4g4 ship A: 53 pools = the candidates the settling leaves less the joins of the judging (" + ship.firstCutPools() + " - " + ship.secondCutJoins() + "), in at most 3 rounds ("
						+ ship.secondCutRounds() + ")");
		floorPlans();
		sharedDoors();
		blasts();
		hitsKept();
		neckRule();
		orientations();
		oracle();
		awkward();
		sliced();
	}

	// ---------------------------------------------------------------- hand-made layouts (rooms are 4 high unless said)

	static void scenarios() {
		// a cabin in the corner of a hold, its door facing x, then z; a cabin against the end wall with the hold passing on both sides
		expect("a cabin in the corner of a hold, door across x", new Model(16, 6, 13).carve(1, 1, 1, 15, 5, 12).wall(10, 1, 1, 11, 5, 7).wall(10, 1, 6, 15, 5, 7).door(10, 1, 3, 11, 3, 4), 2, 2);
		expect("a cabin in the corner of a hold, door across z", new Model(16, 6, 13).carve(1, 1, 1, 15, 5, 12).wall(10, 1, 1, 11, 5, 7).wall(10, 1, 6, 15, 5, 7).door(12, 1, 6, 13, 3, 7), 2, 2);
		expect("a cabin against the end wall, the hold on both sides of it",
				new Model(16, 6, 15).carve(1, 1, 1, 15, 5, 14).wall(10, 1, 5, 15, 5, 10).carve(11, 1, 6, 15, 5, 9).door(10, 1, 7, 11, 3, 8), 2, 2);
		// an island cabin: the hold round it is one pool when its aisles are of a like width (6 and 5) ...
		expect("an island cabin in a hold with aisles 6 and 5 wide: the hold is one pool",
				new Model(20, 6, 17).carve(1, 1, 1, 19, 5, 16).wall(7, 1, 6, 13, 5, 11).carve(8, 1, 7, 12, 5, 10).door(7, 1, 8, 8, 3, 9), 2, 2);
		// ... and two when the aisles one way are two thirds of the others or less (4 against 6): two wide ends, two passages of 16
		expect("an island cabin with aisles 6 and 4 wide: two ends joined by two passages",
				new Model(20, 6, 15).carve(1, 1, 1, 19, 5, 14).wall(7, 1, 5, 13, 5, 10).carve(8, 1, 6, 12, 5, 9).door(7, 1, 7, 8, 3, 8), 3, 2, 16, 16);
		// three rooms: a door in the middle of the wall between two, and a door to the third in the very corner beside that wall
		expect("a door in the corner beside another room's wall", new Model(16, 6, 14).carve(1, 1, 1, 8, 5, 7).carve(9, 1, 1, 15, 5, 7).carve(1, 1, 8, 15, 5, 13)
				.door(8, 1, 3, 9, 3, 4).door(9, 1, 7, 10, 3, 8), 3, 2, 2);
		// two lobbies joined by a passage 2 x 3 with three cabins off it: the lobbies stay apart, the passage is cut once
		Model lobby = new Model(40, 6, 20).carve(1, 1, 1, 6, 5, 19).carve(34, 1, 1, 39, 5, 19).carve(6, 1, 9, 34, 4, 11).carve(8, 1, 1, 32, 5, 8).door(20, 1, 8, 21, 3, 9)
				.carve(8, 1, 12, 19, 5, 19).door(13, 1, 11, 14, 3, 12).carve(21, 1, 12, 32, 5, 19).door(26, 1, 11, 27, 3, 12);
		AircTopology tl = expect("two lobbies, a passage with three cabins off it", lobby, 5, 2, 2, 2, 6);
		AircCoreChecks.check(poolAt(lobby, tl, 3, 2, 3) != poolAt(lobby, tl, 36, 2, 3), "4.4g5 ... and the two lobbies are different pools");
		expect("two rooms, a passage 2 x 2 between them with a side door to a third",
				new Model(38, 6, 20).carve(1, 1, 1, 8, 5, 12).carve(30, 1, 1, 37, 5, 12).carve(8, 1, 5, 30, 3, 7).carve(12, 1, 8, 26, 5, 19).door(19, 1, 7, 20, 3, 8), 3, 2, 4);
		expect("two rooms joined by a passage with a bend", new Model(28, 6, 23).carve(1, 1, 1, 8, 5, 8).carve(8, 1, 3, 22, 3, 5).carve(20, 1, 5, 22, 3, 15).carve(16, 1, 15, 27, 5, 22), 2, 4);
		expect("three rooms joined by a passage with a branch",
				new Model(40, 6, 24).carve(1, 1, 1, 8, 5, 8).carve(32, 1, 1, 39, 5, 8).carve(8, 1, 3, 32, 3, 5).carve(19, 1, 5, 21, 3, 15).carve(14, 1, 15, 27, 5, 23), 3, 4, 4);
		// a passage 2 x 3 between two rooms with a niche in its side and a notch in its ceiling: still one passage, cut once at a mouth.
		// One that steps a cell sideways halfway is cut once too, at the step: there it is 1 x 3, its narrowest (r5; r4 cut it at a
		// mouth of 6 and let the 3 pass inside a pool)
		expect("a passage with a niche and a notch", new Model(36, 6, 14).carve(1, 1, 1, 8, 5, 13).carve(28, 1, 1, 35, 5, 13).carve(8, 1, 6, 28, 4, 8)
				.carve(15, 1, 8, 16, 2, 9).carve(20, 4, 6, 21, 5, 7), 2, 6);
		expect("a passage that steps a cell sideways halfway is cut at the step", new Model(36, 6, 14).carve(1, 1, 1, 8, 5, 13).carve(28, 1, 1, 35, 5, 13).carve(8, 1, 6, 18, 4, 8)
				.carve(18, 1, 7, 28, 4, 9), 2, 3);
		// small spaces behind a door: a 2 x 2 x 2 closet holds a box with a face of 4 (1.5 x the door's 2 is 3); one a cell wide does not
		expect("a closet 2 x 2 x 2 behind a door 1 x 2", new Model(12, 6, 9).carve(1, 1, 1, 8, 5, 8).carve(9, 1, 3, 11, 3, 5).door(8, 1, 3, 9, 3, 4), 2, 2);
		expect("a closet 1 x 2 x 2 behind a door 1 x 2 is part of the room", new Model(11, 6, 9).carve(1, 1, 1, 8, 5, 8).carve(9, 1, 3, 10, 3, 5).carve(8, 1, 3, 9, 3, 4), 1);
		expect("a dead-end passage 1 x 3 with two cabins, behind a door 1 x 2", new Model(26, 6, 15).carve(1, 1, 1, 8, 5, 14).door(8, 1, 7, 9, 3, 8).carve(9, 1, 7, 24, 4, 8)
				.carve(11, 1, 1, 17, 5, 6).door(14, 1, 6, 15, 3, 7).carve(11, 1, 9, 17, 5, 14).door(14, 1, 8, 15, 3, 9), 4, 2, 2, 2);
		// walls 1 to 4 thick, holes that taper through the wall: one opening, of the narrowest section
		for (int thick = 1; thick <= 4; thick++) {
			expect("a door 1 x 2 through a wall " + thick + " thick", new Model(16 + thick, 6, 9).carve(1, 1, 1, 8, 5, 8).carve(8 + thick, 1, 1, 15 + thick, 5, 8).door(8, 1, 4, 8 + thick, 3, 5), 2, 2);
		}
		expect("a hole tapering 9, 6, 2 through a wall 3 thick",
				new Model(19, 6, 9).carve(1, 1, 1, 8, 5, 8).carve(11, 1, 1, 18, 5, 8).door(8, 1, 3, 9, 4, 6).door(9, 1, 3, 10, 3, 6).door(10, 1, 4, 11, 3, 5), 2, 2);
		expect("a hole tapering 9, 6, 4 through a wall 3 thick",
				new Model(19, 6, 9).carve(1, 1, 1, 8, 5, 8).carve(11, 1, 1, 18, 5, 8).door(8, 1, 3, 9, 4, 6).door(9, 1, 3, 10, 3, 6).door(10, 1, 3, 11, 3, 5), 2, 4);
		// several doors between the same two rooms are several openings (each is judged on its own), and so are nine hatches in a deck
		Model six = new Model(16, 6, 14).carve(1, 1, 1, 15, 5, 5).carve(1, 1, 6, 15, 5, 13);
		for (int k = 0; k < 6; k++) six.door(2 + 2 * k, 1, 5, 3 + 2 * k, 3, 6);
		expect("six doors between the same two rooms", six, 2, 2, 2, 2, 2, 2, 2);
		Model hatches = new Model(10, 11, 10).carve(1, 1, 1, 9, 5, 9).carve(1, 6, 1, 9, 10, 9);
		for (int k = 0; k < 9; k++) hatches.door(1 + 3 * (k % 3), 5, 1 + 3 * (k / 3), 3 + 3 * (k % 3), 6, 3 + 3 * (k / 3));
		expect("nine hatches 2 x 2 in a deck", hatches, 2, 4, 4, 4, 4, 4, 4, 4, 4, 4);
		// a trunk 2 x 2 from the lower deck up through the middle one into the upper, with a side door on the middle deck
		expect("a trunk through a deck with a side door on it", new Model(14, 16, 10).carve(1, 1, 1, 13, 5, 9).carve(1, 6, 1, 13, 10, 9).carve(1, 11, 1, 13, 15, 9)
				.wall(3, 6, 3, 7, 10, 7).carve(4, 5, 4, 6, 11, 6).door(6, 6, 4, 7, 8, 5), 3, 2, 4);
		// things standing in a room: an engine that leaves a ring of 20 cells of a section of 60 cuts the room, a smaller one does not
		expect("an engine room 24 x 12 x 5 with an engine leaving a ring of 20: two pools", new Model(26, 7, 14).carve(1, 1, 1, 25, 6, 13).wall(8, 1, 2, 16, 5, 12), 2, 20);
		expect("the same with an engine leaving a ring of 36: one pool", new Model(26, 7, 14).carve(1, 1, 1, 25, 6, 13).wall(8, 1, 3, 16, 4, 11), 1);
		Model pillars = new Model(28, 7, 15).carve(1, 1, 1, 27, 6, 14);
		for (int k = 0; k < 15; k++) pillars.wall(3 + 5 * (k % 5), 1, 3 + 4 * (k / 5), 4 + 5 * (k % 5), 6, 4 + 4 * (k / 5));
		expect("a hold with 15 pillars", pillars, 1);
		expect("a tank with one pillar in its middle", new Model(23, 8, 23).carve(1, 1, 1, 22, 7, 22).wall(11, 1, 11, 12, 7, 12), 1);
		// a long room with a cabin off each long wall: the room is one pool whatever the doors do to its cross-sections
		expect("a long room 4 wide with a cabin off each side", new Model(14, 5, 16).carve(1, 1, 6, 13, 4, 10).carve(2, 1, 1, 7, 4, 5).door(4, 1, 5, 5, 3, 6)
				.carve(7, 1, 11, 12, 4, 15).door(9, 1, 10, 10, 3, 11), 3, 2, 2);
		// a passage 3 wide all round a block, and a room in the shape of a U: no part is wider than the rest
		expect("a ring 3 wide round a block", new Model(16, 5, 14).carve(1, 1, 1, 15, 4, 13).wall(4, 1, 4, 12, 4, 10), 1);
		expect("a room in the shape of a U, 4 wide", new Model(16, 5, 14).carve(1, 1, 1, 15, 4, 13).wall(5, 1, 5, 11, 4, 13), 1);
		// an opening in three pieces (rows 1 x 4, each shifted by 2) is one opening of 12: too wide for rooms whose section is 12
		expect("an opening of three shifted rows between two rooms 3 x 4 across", new Model(9, 6, 10).carve(1, 1, 1, 4, 5, 9).carve(5, 1, 1, 8, 5, 9)
				.carve(4, 1, 1, 5, 2, 5).carve(4, 2, 3, 5, 3, 7).carve(4, 3, 5, 5, 4, 9), 1);
		// a big room (smallest face 120) in the corner of a bigger space, its two walls open for 4 x 10 cells each up to the corner, the
		// corner post gone too: the faces of the room towards the space meet along the corner, one opening of 80, over the cap
		expect("an opening of 40 cells in each of two walls of a room, meeting round its corner, is one opening of 80", new Model(28, 12, 28).carve(1, 1, 1, 13, 11, 13)
				.carve(14, 1, 1, 27, 11, 27).carve(1, 1, 14, 14, 11, 27).carve(13, 1, 9, 14, 11, 13).carve(9, 1, 13, 13, 11, 14), 1);
		// the same two holes where each leads into a room of its own side (the three rooms beyond are one space). A partition into
		// two pools with openings [40, 40] exists: the cells in the walls' thickness with the corner room, the two holes then open
		// apart from each other into the space beyond. KNOWN RESIDUAL of r6: each hole's cells are given to the larger of the two
		// spaces they touch equally, the space beyond; the two openings then meet round the room's own corner, one opening of 80,
		// and the room is joined (r5 gave the two pools). Kept here so a change either way is seen; see the card's 8.7.
		expect("KNOWN RESIDUAL two holes of 40 round a corner post taken away, each into its own wall's far side (a partition into 2 pools, openings [40, 40], exists)",
				new Model(28, 12, 28).carve(1, 1, 1, 13, 11, 13)
				.carve(14, 1, 1, 27, 11, 13).carve(1, 1, 14, 13, 11, 27).carve(14, 1, 16, 27, 11, 27).carve(13, 1, 16, 14, 11, 27).carve(20, 1, 13, 27, 11, 16)
				.carve(13, 1, 9, 14, 11, 13).carve(9, 1, 13, 13, 11, 14).carve(13, 1, 13, 14, 11, 14), 1);
		// a slanted room (rows a cell apart): its boxes are single rows, a box 1.5 times as wide as a 3 x 2 doorway exists across them
		Model slant = new Model(30, 6, 17);
		for (int row = 0; row < 8; row++) slant.carve(1 + row, 1, 2 + row, 11 + row, 5, 3 + row);
		expect("a slanted room behind a doorway 3 x 2", slant.carve(1, 1, 11, 29, 5, 16).door(10, 1, 10, 13, 3, 11), 2, 6);
		// the same idea turned: layers a cell apart in x, 2 thick in z; the widest box is thin in z (found only by squares across z)
		Model thin = new Model(30, 12, 11);
		for (int k = 0; k < 8; k++) thin.carve(1 + k, 1 + k, 1, 11 + k, 2 + k, 3);
		expect("a slanted room 2 thick behind a doorway 3 x 2", thin.carve(1, 1, 4, 29, 10, 10).door(6, 4, 3, 9, 6, 4), 2, 6);
		// twelve diagonal rooms (bands 5 wide between walls a cell thick), each behind a doorway 3 x 2 off one passage. The widest box
		// in a band has a face of 9 (3 x 3 across, 4 high): just enough. Their bounds lie over each other and add up to more than the
		// grid, so the widths are found for all of them in one sweep of the grid.
		Model bands = new Model(80, 6, 80).carve(1, 1, 1, 79, 5, 4);
		for (int k = 0; k < 12; k++) {
			int c = 6 * k - 2;
			for (int z = 5; z < 79; z++) for (int x = Math.max(1, z + c + 1); x <= Math.min(78, z + c + 5); x++) bands.carve(x, 1, z, x + 1, 5, z + 1);
			bands.door(5 + c + 2, 1, 4, 5 + c + 5, 3, 5);
		}
		expect("twelve diagonal rooms off one passage, each behind a doorway 3 x 2", bands, 13, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6, 6);
		// a hold with an island (its corners come out as candidates of their own) and a side room whose door opens into one corner
		Model side = new Model(27, 6, 15).carve(1, 1, 1, 19, 5, 14).wall(7, 1, 5, 13, 5, 10).carve(20, 1, 1, 26, 5, 7).door(19, 1, 2, 20, 3, 3);
		AircTopology ts = AircSegmenter.run(side.grid());
		int hold = poolAt(side, ts, 2, 2, 2), room = poolAt(side, ts, 23, 2, 3);
		AircCoreChecks.check(hold >= 0 && room >= 0 && hold != room && judge(side, side.pools(ts))[2] == 0,
				"4.4g5 a room whose door opens into the corner of a hold round an island stays a pool of its own");
		seen.add(side);

		// r4 review, where the wall's own plane runs on into another space beside the doorway: a doorway in the end cell of the wall
		// between two cabins with the passage's doorway in the junction cell; a hit under a door's threshold; a door hit wider with a
		// dent over the wall. And two rooms that meet with no wall cell between them.
		expect("a doorway shared by two cabins at a T of walls, the passage's doorway in the junction cell",
				new Model(11, 5, 9).carve(1, 1, 1, 5, 4, 5).carve(6, 1, 1, 10, 4, 5).carve(1, 1, 6, 10, 4, 8).door(5, 1, 4, 6, 3, 5).door(5, 1, 5, 6, 3, 6), 3, 2, 2);
		expect("the same with cabins 8 x 4 x 8 and a hall 12 deep",
				new Model(19, 6, 23).carve(1, 1, 1, 9, 5, 9).carve(10, 1, 1, 18, 5, 9).carve(1, 1, 10, 18, 5, 22).door(9, 1, 8, 10, 3, 9).door(9, 1, 9, 10, 3, 10), 3, 2, 2);
		expect("two rooms over a hold with a door between the two", new Model(13, 9, 7).carve(1, 1, 1, 12, 4, 6).carve(1, 5, 1, 6, 8, 6).carve(7, 5, 1, 12, 8, 6).door(6, 5, 3, 7, 7, 4), 3, 2);
		expect("... and the deck cell under the door's threshold shot away",
				new Model(13, 9, 7).carve(1, 1, 1, 12, 4, 6).carve(1, 5, 1, 6, 8, 6).carve(7, 5, 1, 12, 8, 6).door(6, 5, 3, 7, 7, 4).door(6, 4, 3, 7, 5, 4), 3, 1, 2);
		expect("a room 3 x 2 x 3 beside a room 8 x 2 x 8, door 1 x 2", new Model(14, 5, 10).carve(1, 1, 1, 4, 3, 4).carve(5, 1, 1, 13, 3, 9).door(4, 1, 2, 5, 3, 3), 2, 2);
		expect("... the door hit to 2 x 2 and the ceiling over the wall dented a cell deep",
				new Model(14, 5, 10).carve(1, 1, 1, 4, 3, 4).carve(5, 1, 1, 13, 3, 9).door(4, 1, 2, 5, 3, 4).door(4, 3, 1, 5, 4, 4), 2, 4);
		expect("two rooms 8 x 3 x 8 that meet corner to corner over 3 faces, no wall cell between them", new Model(18, 5, 17).carve(1, 1, 1, 9, 4, 9).carve(9, 1, 8, 17, 4, 16), 2, 3);

		// many openings between the same two rooms (12 x 12 x 45 each): twenty holes 2 x 2 are twenty openings, each judged on its own
		// (together they would be 80, over the cap); 64 single cells likewise; with 65 the pieces are too many to pair and are taken
		// as one opening of 65: one pool (OPENING_PARTS)
		Model twenty = new Model(27, 14, 47).carve(1, 1, 1, 13, 13, 46).carve(14, 1, 1, 26, 13, 46);
		for (int k = 0; k < 20; k++) twenty.door(13, 2 + 5 * (k % 2), 2 + 4 * (k / 2), 14, 4 + 5 * (k % 2), 4 + 4 * (k / 2));
		int[] fours = new int[20];
		Arrays.fill(fours, 4);
		expect("twenty holes 2 x 2 between two big rooms", twenty, 2, fours);
		Model many = new Model(27, 14, 47).carve(1, 1, 1, 13, 13, 46).carve(14, 1, 1, 26, 13, 46);
		for (int k = 0; k < 64; k++) many.door(13, 2 + 2 * (k % 4), 2 + 2 * (k / 4), 14, 3 + 2 * (k % 4), 3 + 2 * (k / 4));
		int[] ones = new int[64];
		Arrays.fill(ones, 1);
		expect("64 single cells open between two big rooms", many, 2, ones);
		many.door(13, 10, 2, 14, 11, 3);
		AircCoreChecks.check(AircSegmenter.run(many.grid()).pools() == 1, "4.4g5 ... and one more: one pool");

		// joins that follow from one another, one a round (r4 review): a hall along seventeen rooms; every room has a hole of 40 into
		// the hall and one of 30 into the room before, the two meeting round the corner post; the first room's hole into the hall is
		// 70. Once a room is one pool with the hall, the next room's two holes are one opening of 70 between the same two pools.
		int rooms = 17, across = 1;
		int[] from = new int[rooms], len = new int[rooms];
		for (int i = 0; i < rooms; i++) {
			len[i] = 14 + (rooms - 1 - i);
			from[i] = across;
			across += len[i] + 1;
		}
		Model chain = new Model(across, 12, 27).carve(1, 1, 14, across - 1, 11, 26);
		for (int i = 0; i < rooms; i++) {
			chain.carve(from[i], 1, 1, from[i] + len[i], 11, 13).door(from[i], 1, 13, from[i] + (i == 0 ? 7 : 4), 11, 14);
			if (i > 0) chain.door(from[i] - 1, 1, 8, from[i], 7, 13);
		}
		AircSegmenter cs = segment(chain);
		AircCoreChecks.check(cs.result().pools() == 1, "4.4g5 a hall and seventeen rooms that join one after another, a round each: one pool in the end (" + cs.secondCutRounds() + " rounds)");

		// which room the cells of a doorway go to: the bigger one, wherever it lies (both rooms have their first cells on the widest
		// faces, the smaller room's first)
		for (int turn = 0; turn < 2; turn++) {
			Model two = new Model(12, 6, 33).carve(1, 1, 1, 11, 5, 11).carve(1, 1, 12, 11, 5, 32).door(5, 1, 11, 6, 3, 12);
			if (turn == 1) two = two.turned(2, false);
			AircTopology tt = AircSegmenter.run(two.grid());
			int doorway = turn == 0 ? poolAt(two, tt, 5, 1, 11) : poolAt(two, tt, 6, 1, 21), big = turn == 0 ? poolAt(two, tt, 5, 2, 25) : poolAt(two, tt, 6, 2, 7);
			AircCoreChecks.check(tt.pools() == 2 && doorway == big, "4.4g5 a doorway's cells go to the bigger of its two rooms (the small room " + (turn == 0 ? "first" : "last") + " in the grid)");
		}

		// a lobby in the shape of a plus, 6 high, arms a cell wide: its cells hang together by faces 6 wide and it has 54 of them (the
		// first cut lets it stand beside a door of 4), but its widest box is an arm, face 5: not wide enough. Doors of 4 to a small
		// room and to a big one: it joins the bigger (the small room comes first in the grid)
		Model plus = new Model(13, 8, 22).carve(4, 1, 1, 7, 7, 3).carve(5, 1, 4, 6, 7, 9).carve(3, 1, 6, 8, 7, 7).carve(1, 1, 10, 12, 7, 21).door(5, 1, 3, 6, 5, 4).door(5, 1, 9, 6, 5, 10);
		AircSegmenter ps = segment(plus);
		AircTopology tp = ps.result();
		AircCoreChecks.check(tp.pools() == 2 && ps.firstCutPools() == 3 && poolAt(plus, tp, 5, 3, 6) == poolAt(plus, tp, 6, 3, 15) && poolAt(plus, tp, 5, 3, 2) != poolAt(plus, tp, 6, 3, 15),
				"4.4g5 a lobby that only the exact width shows too narrow joins the bigger of the two rooms behind its equal doors (candidates " + ps.firstCutPools() + ", pools " + tp.pools() + ")");
		seen.add(plus);
	}

	// ---------------------------------------------------------------- floor plans with a known answer

	/** A deck 32 x 22, 4 high, cut by walls into rooms 3 cells wide or more; {axis, position, from, to} of every wall. */
	static Model plan(Random r, List<int[]> walls) {
		Model m = new Model(34, 6, 24).carve(1, 1, 1, 33, 5, 23);
		split(m, r, walls, 1, 1, 33, 23, 0);
		return m;
	}

	static void split(Model m, Random r, List<int[]> walls, int x0, int z0, int x1, int z1, int depth) {
		int w = x1 - x0, d = z1 - z0;
		if (depth > 5 || (w < 7 && d < 7) || r.nextInt(8) == 0) return;
		if (w >= d ? w >= 7 : d < 7) {
			int p = x0 + 3 + r.nextInt(w - 6);
			m.wall(p, 1, z0, p + 1, 5, z1);
			walls.add(new int[]{0, p, z0, z1});
			split(m, r, walls, x0, z0, p, z1, depth + 1);
			split(m, r, walls, p + 1, z0, x1, z1, depth + 1);
		} else {
			int p = z0 + 3 + r.nextInt(d - 6);
			m.wall(x0, 1, p, x1, 5, p + 1);
			walls.add(new int[]{2, p, x0, x1});
			split(m, r, walls, x0, z0, x1, p, depth + 1);
			split(m, r, walls, x0, p + 1, x1, z1, depth + 1);
		}
	}

	/** Is cell q of the wall one with a room's floor on both sides? */
	static boolean between(Model m, int[] w, int q) {
		int xa = w[0] == 0 ? w[1] - 1 : q, za = w[0] == 0 ? q : w[1] - 1, xb = w[0] == 0 ? w[1] + 1 : q, zb = w[0] == 0 ? q : w[1] + 1;
		return !m.solid[m.i(xa, 1, za)] && !m.door[m.i(xa, 1, za)] && !m.solid[m.i(xb, 1, zb)] && !m.door[m.i(xb, 1, zb)];
	}

	/** The stretches of the walls that part two rooms; with doors > 0 every stretch gets that many doors 1 x 2, anywhere along it. */
	static List<int[]> stretches(Model m, List<int[]> walls) {
		ArrayList<int[]> out = new ArrayList<>();
		for (int[] w : walls) {
			for (int q = w[2]; q < w[3]; q++) {
				if (!between(m, w, q)) continue;
				int q1 = q;
				while (q1 < w[3] && between(m, w, q1)) q1++;
				out.add(new int[]{w[0], w[1], q, q1});
				q = q1;
			}
		}
		return out;
	}

	static void doorIn(Model m, int[] st, int q) {
		if (st[0] == 0) m.door(st[1], 1, q, st[1] + 1, 3, q + 1);
		else m.door(q, 1, st[1], q + 1, 3, st[1] + 1);
	}

	static Model planWithDoors(long seed, int doors) {
		Random r = new Random(seed);
		ArrayList<int[]> walls = new ArrayList<>();
		Model m = plan(r, walls);
		for (int[] st : stretches(m, walls)) {
			ArrayList<Integer> at = new ArrayList<>();
			for (int q = st[2]; q < st[3]; q++) at.add(q);
			for (int k = 0; k < doors && !at.isEmpty(); k++) {
				// two doors of a stretch never side by side (that would be one door 2 wide)
				int q = at.get(r.nextInt(at.size()));
				doorIn(m, st, q);
				at.removeIf(o -> Math.abs(o - q) <= 1);
			}
		}
		return m;
	}

	/** As above, but some stretches of wall are taken away whole (rooms of every shape); the others get one door. */
	static Model planWithGaps(long seed, double gone) {
		Random r = new Random(seed);
		ArrayList<int[]> walls = new ArrayList<>();
		Model m = plan(r, walls);
		ArrayList<int[]> kept = new ArrayList<>();
		for (int[] st : stretches(m, walls)) {
			if (r.nextDouble() < gone) {
				if (st[0] == 0) m.carve(st[1], 1, st[2], st[1] + 1, 5, st[3]);
				else m.carve(st[2], 1, st[1], st[3], 5, st[1] + 1);
			} else kept.add(st);
		}
		for (int[] st : kept) {
			// a door only where the wall still stands on both sides of it and parts two floors
			ArrayList<Integer> at = new ArrayList<>();
			for (int q = st[2]; q < st[3]; q++) {
				int xl = st[0] == 0 ? st[1] : q - 1, zl = st[0] == 0 ? q - 1 : st[1], xr = st[0] == 0 ? st[1] : q + 1, zr = st[0] == 0 ? q + 1 : st[1];
				if (between(m, st, q) && m.solid[m.i(xl, 1, zl)] && m.solid[m.i(xr, 1, zr)]) at.add(q);
			}
			if (!at.isEmpty()) doorIn(m, st, at.get(r.nextInt(at.size())));
		}
		return m;
	}

	static void floorPlans() {
		int plans = 0, right = 0, rooms = 0, doors = 0, firstCutRight = 0;
		String first = null;
		for (int seed = 0; seed < 300; seed++) {
			Model m = planWithDoors(5000 + seed, 1 + seed % 2);
			AircSegmenter job = segment(m);
			AircTopology t = job.result();
			int[] pool = m.pools(t), j = judge(m, pool);
			int doorCells = 0;
			for (boolean d : m.door) if (d) doorCells++;
			List<int[]> open = openings(m, pool);
			boolean ok = j[1] == 0 && j[2] == 0 && t.pools() == j[0] && open.size() * 2 == doorCells && interPoolArea(t) == doorCells;
			if (job.firstCutPools() - job.secondCutJoins() == t.pools()) firstCutRight++;
			for (int[] o : open) ok &= o[2] == 2;
			plans++;
			rooms += j[0];
			doors += doorCells / 2;
			if (ok) right++;
			else if (first == null) first = "seed " + seed + ": rooms " + j[0] + " pools " + t.pools() + " split " + j[1] + " merged " + j[2] + " openings " + Arrays.toString(areas(open));
		}
		System.out.println("INFO floor plans: " + plans + " plans, " + rooms + " rooms, " + doors + " doors; right " + right + (first == null ? "" : "; first wrong " + first));
		AircCoreChecks.check(right == plans, "4.4g6 300 floor plans with doors anywhere along the walls (corners too): every room one pool, every door one opening of area 2");
		AircCoreChecks.check(firstCutRight == plans, "4.4g6 ... and the pools are the candidates the settling leaves less the joins of the judging: " + firstCutRight + " of " + plans);
		// rooms of every shape: no pool may span a door, and what is left between pools must be necks (the oracle below)
		int merged = 0, notNecks = 0;
		String firstGap = null;
		for (int seed = 0; seed < 200; seed++) {
			Model m = planWithGaps(9000 + seed, seed % 2 == 0 ? 0.3 : 0.6);
			AircTopology t = AircSegmenter.run(m.grid());
			int[] pool = m.pools(t);
			if (judge(m, pool)[2] > 0) merged++;
			String bad = necksOnly(m, pool);
			if (bad != null) {
				notNecks++;
				if (firstGap == null) firstGap = "seed " + seed + ": " + bad;
			}
		}
		System.out.println("INFO floor plans with stretches of wall taken away: 200 plans, a pool across a door in " + merged + ", an opening that is no neck in " + notNecks
				+ (firstGap == null ? "" : "; first " + firstGap));
		AircCoreChecks.check(merged == 0, "4.4g6 200 floor plans with stretches of wall taken away (rooms of every shape): no pool reaches across a door");
		AircCoreChecks.check(notNecks == 0, "4.4g6 ... and every opening left between two pools is a neck");
	}

	// ---------------------------------------------------------------- doorways at the ends of walls (r4 review)

	/**
	 * A floor plan with one door in every stretch of wall, and one doorway more at a T of walls: the junction cell and the end cell of
	 * the stem behind it are opened, so the two rooms either side of the stem and the room across the bar share it. null when the plan
	 * has no such T clear of the doors.
	 */
	static Model planWithSharedDoor(long seed) {
		Random r = new Random(seed);
		ArrayList<int[]> walls = new ArrayList<>();
		Model m = plan(r, walls);
		for (int[] st : stretches(m, walls)) doorIn(m, st, st[2] + r.nextInt(st[3] - st[2]));
		ArrayList<int[]> tees = new ArrayList<>();
		int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
		for (int z = 2; z < m.Z - 2; z++) for (int x = 2; x < m.X - 2; x++) {
			if (!m.solid[m.i(x, 1, z)] || doorNear(m, x, z)) continue;
			for (int[] d : dirs) {
				// the stem runs from the junction (x, z) along d; the bar across it; the third room on the other side of the bar
				int sx = x + d[0], sz = z + d[1], px = d[1], pz = d[0];
				if (sx + d[0] < 1 || sz + d[1] < 1 || sx + d[0] >= m.X - 1 || sz + d[1] >= m.Z - 1) continue;
				boolean bar = m.solid[m.i(x + px, 1, z + pz)] && m.solid[m.i(x - px, 1, z - pz)];
				boolean stem = m.solid[m.i(sx, 1, sz)] && m.solid[m.i(sx + d[0], 1, sz + d[1])] && !m.solid[m.i(sx + px, 1, sz + pz)] && !m.solid[m.i(sx - px, 1, sz - pz)];
				if (bar && stem && !m.solid[m.i(x - d[0], 1, z - d[1])]) tees.add(new int[]{x, z, sx, sz});
			}
		}
		if (tees.isEmpty()) return null;
		int[] t = tees.get(r.nextInt(tees.size()));
		return m.door(t[0], 1, t[1], t[0] + 1, 3, t[1] + 1).door(t[2], 1, t[3], t[2] + 1, 3, t[3] + 1);
	}

	static boolean doorNear(Model m, int x, int z) {
		for (int dz = -2; dz <= 2; dz++) for (int dx = -2; dx <= 2; dx++) {
			int xx = x + dx, zz = z + dz;
			if (xx >= 0 && zz >= 0 && xx < m.X && zz < m.Z && m.door[m.i(xx, 1, zz)]) return true;
		}
		return false;
	}

	static void sharedDoors() {
		int plans = 0, joined = 0;
		String first = null;
		for (int seed = 0; seed < 400; seed++) {
			Model m = planWithSharedDoor(61000 + seed);
			if (m == null) continue;
			plans++;
			AircTopology t = AircSegmenter.run(m.grid());
			int[] j = judge(m, m.pools(t));
			if (j[2] > 0) {
				joined++;
				if (first == null) first = "seed " + seed + ": rooms " + j[0] + " pools " + t.pools();
			}
			if (plans <= 12) seen.add(m);
		}
		System.out.println("INFO doorways shared at a T of walls: " + plans + " floor plans; a pool over two rooms in " + joined + (first == null ? "" : "; first " + first));
		AircCoreChecks.check(plans >= 150 && joined == 0, "4.4g11 floor plans with a doorway in the end cell of a wall and the junction cell behind it (" + plans + " plans): no pool reaches over two rooms");
	}

	// ---------------------------------------------------------------- battle damage (r4 review)

	/** Decks of floor plans one over the other (each 4 high, a cell of deck between), doors in every stretch of wall, some hatches 1 x 1 and 2 x 2. */
	static Model decks(long seed, int count) {
		Random r = new Random(seed);
		Model m = new Model(34, 5 * count + 1, 24);
		for (int k = 0; k < count; k++) {
			Model deck = planWithDoors(seed * 31 + k, 1);
			for (int y = 1; y < 5; y++) for (int z = 0; z < deck.Z; z++) for (int x = 0; x < deck.X; x++) {
				m.solid[m.i(x, 5 * k + y, z)] = deck.solid[deck.i(x, y, z)];
				m.door[m.i(x, 5 * k + y, z)] = deck.door[deck.i(x, y, z)];
			}
		}
		for (int k = 1; k < count; k++) {
			for (int tries = 0, made = 0; tries < 200 && made < 4; tries++) {
				int size = 1 + r.nextInt(2), x = 1 + r.nextInt(32 - size), z = 1 + r.nextInt(22 - size), y = 5 * k;
				boolean fits = true;
				// room floor below and above, clear of doors and of other hatches
				for (int zz = z - 1; zz <= z + size && fits; zz++) for (int xx = x - 1; xx <= x + size && fits; xx++) {
					fits = !m.solid[m.i(xx, y - 1, zz)] && !m.door[m.i(xx, y - 1, zz)] && !m.solid[m.i(xx, y + 1, zz)] && !m.door[m.i(xx, y + 1, zz)] && m.solid[m.i(xx, y, zz)];
				}
				if (!fits) continue;
				m.door(x, y, z, x + size, y + 1, z + size);
				made++;
			}
		}
		return m;
	}

	/**
	 * For every room of {@code room} (a number per cell, negative: none) among {@code which}: the widest flat opening onto it in the
	 * hull m, that is the largest connected patch of open faces in one plane that has a face between a cell of the room and a cell
	 * that is not of it. By flood, plane by plane.
	 */
	static HashMap<Integer, Integer> flatOpenings(Model m, int[] room, java.util.Set<Integer> which) {
		HashMap<Integer, Integer> widest = new HashMap<>();
		int n = m.X * m.Y * m.Z;
		int[] step = {1, m.X * m.Z, m.X}, dim = {m.X, m.Y, m.Z};
		int[] stack = new int[n], co = new int[3];
		boolean[] done = new boolean[n];
		ArrayList<Integer> patch = new ArrayList<>();
		for (int axis = 0; axis < 3; axis++) {
			Arrays.fill(done, false);
			int u = (axis + 1) % 3, v = (axis + 2) % 3;
			for (int c0 = 0; c0 < n; c0++) {
				if (done[c0] || !faceOpen(m, c0, axis, step, dim, co)) continue;
				patch.clear();
				int sp = 0;
				stack[sp++] = c0;
				done[c0] = true;
				while (sp > 0) {
					int c = stack[--sp];
					patch.add(c);
					for (int k = 0; k < 4; k++) {
						int w = k < 2 ? u : v, e = c + (k % 2 == 0 ? step[w] : -step[w]);
						coords(m, c, co);
						int at = co[w] + (k % 2 == 0 ? 1 : -1);
						if (at < 0 || at >= dim[w] || done[e] || !faceOpen(m, e, axis, step, dim, co)) continue;
						done[e] = true;
						stack[sp++] = e;
					}
				}
				for (int c : patch) {
					int a = room[c], b = room[c + step[axis]];
					if (a == b) continue;
					if (a >= 0 && which.contains(a)) widest.merge(a, patch.size(), Math::max);
					if (b >= 0 && which.contains(b)) widest.merge(b, patch.size(), Math::max);
				}
			}
		}
		return widest;
	}

	static void coords(Model m, int c, int[] co) {
		co[0] = c % m.X;
		co[2] = c / m.X % m.Z;
		co[1] = c / m.X / m.Z;
	}

	static boolean faceOpen(Model m, int c, int axis, int[] step, int[] dim, int[] co) {
		coords(m, c, co);
		return co[axis] + 1 < dim[axis] && !m.solid[c] && !m.solid[c + step[axis]];
	}

	/**
	 * A hull of decks that comes out right (every room one pool); then one hit: a cube of 1, 2 or 3 cells a side of its structure taken
	 * away. A room stands in the damaged hull when every flat opening onto it is at most 2/3 of its width (the largest smallest-face
	 * of a box in it): by the rule nothing can then be joined to it across one flat opening. Two rooms that both stand must not be one
	 * pool. (Rooms that do not stand may be: a hole as wide as the room makes them one space.)
	 */
	/**
	 * How finely the damaged hulls are cut, as one number: 90 hulls of decks, 30 hits of 1 to 5 cells a side each, the pools left
	 * added up. The rules of the settling (which pool a remainder is given to, what already lies between two pools, pools that
	 * will hardly stay two) each cost pools here when broken; the number is what r6 gives as delivered, and may only go up.
	 */
	static void hitsKept() {
		long pools = 0;
		int hits = 0, notNecks = 0;
		for (int seed = 0; seed < 90; seed++) {
			Model m = decks(73000 + seed, 2 + seed % 2);
			Random r = new Random(seed);
			for (int shot = 0; shot < 30; shot++) {
				int size = 1 + r.nextInt(5), x = 1 + r.nextInt(m.X - 1 - size), y = 1 + r.nextInt(m.Y - 1 - size), z = 1 + r.nextInt(m.Z - 1 - size);
				Model d = new Model(m.X, m.Y, m.Z);
				System.arraycopy(m.solid, 0, d.solid, 0, m.solid.length);
				System.arraycopy(m.door, 0, d.door, 0, m.door.length);
				for (int yy = y; yy < y + size; yy++) for (int zz = z; zz < z + size; zz++) for (int xx = x; xx < x + size; xx++) {
					int c = d.i(xx, yy, zz);
					if (d.solid[c]) {
						d.solid[c] = false;
						d.door[c] = true;
					}
				}
				AircTopology t = AircSegmenter.run(d.grid());
				pools += t.pools();
				hits++;
				if (shot % 10 == 0 && necksOnly(d, d.pools(t)) != null) notNecks++;
			}
		}
		System.out.println("INFO hits kept apart: " + hits + " hits of 1 to 5 cells a side on 90 hulls, pools left in all " + pools);
		AircCoreChecks.check(pools >= 97787, "4.4g13 " + hits + " hits of 1 to 5 cells a side: the pools left add up to at least 97787 (" + pools + ")");
		AircCoreChecks.check(notNecks == 0, "4.4g13 ... and every opening left is a neck (every tenth hit checked by the brute-force oracle)");
	}

	static void blasts() {
		int hits = 0, withTwoStanding = 0, standingJoined = 0, oneCell = 0, oneCellJoined = 0, anyJoined = 0, notNecks = 0;
		String first = null;
		for (int seed = 0; seed < 90; seed++) {
			Model m = decks(73000 + seed, 2 + seed % 2);
			AircTopology t0 = AircSegmenter.run(m.grid());
			int[] pool0 = m.pools(t0), j0 = judge(m, pool0);
			if (j0[1] != 0 || j0[2] != 0) continue;
			if (seed < 6) seen.add(m);
			HashMap<Integer, Integer> width0 = new HashMap<>();
			Random r = new Random(seed);
			for (int shot = 0; shot < 12; shot++) {
				int size = 1 + r.nextInt(3), x = 1 + r.nextInt(m.X - 1 - size), y = 1 + r.nextInt(m.Y - 1 - size), z = 1 + r.nextInt(m.Z - 1 - size);
				Model d = new Model(m.X, m.Y, m.Z);
				System.arraycopy(m.solid, 0, d.solid, 0, m.solid.length);
				System.arraycopy(m.door, 0, d.door, 0, m.door.length);
				// the rooms as they were; the cells the hit opens belong to none
				int[] room = pool0.clone();
				java.util.HashSet<Integer> touched = new java.util.HashSet<>();
				boolean opened = false;
				for (int yy = y; yy < y + size; yy++) for (int zz = z; zz < z + size; zz++) for (int xx = x; xx < x + size; xx++) {
					int c = d.i(xx, yy, zz);
					if (!d.solid[c]) continue;
					d.solid[c] = false;
					d.door[c] = true;
					room[c] = -5;
					opened = true;
				}
				if (!opened) continue;
				for (int yy = y; yy < y + size; yy++) for (int zz = z; zz < z + size; zz++) for (int xx = x; xx < x + size; xx++) {
					int c = d.i(xx, yy, zz);
					if (room[c] != -5) continue;
					for (int e : d.neighbours(c)) if (e >= 0 && room[e] >= 0) touched.add(room[e]);
				}
				if (touched.size() < 2) continue;
				hits++;
				HashMap<Integer, Integer> flat = flatOpenings(d, room, touched);
				java.util.HashSet<Integer> standing = new java.util.HashSet<>();
				for (int q : touched) if (3 * flat.getOrDefault(q, 0) <= 2 * width0.computeIfAbsent(q, k -> widest(m, pool0, k))) standing.add(q);
				AircTopology t1 = AircSegmenter.run(d.grid());
				int[] pool1 = d.pools(t1);
				HashMap<Integer, java.util.HashSet<Integer>> roomsOf = new HashMap<>();
				// every old room, not only the ones the hit touches: a touched room may be joined to one further off (a room the hit
				// does not touch has the openings it had, and stands)
				for (int c = 0; c < room.length; c++) if (room[c] >= 0 && !m.door[c] && pool1[c] >= 0) roomsOf.computeIfAbsent(pool1[c], k -> new java.util.HashSet<>()).add(room[c]);
				boolean any = false, bad = false;
				for (java.util.HashSet<Integer> rooms : roomsOf.values()) {
					int st = 0, hit = 0;
					for (int q : rooms) {
						if (touched.contains(q)) hit++;
						if (!touched.contains(q) || standing.contains(q)) st++;
					}
					any |= rooms.size() > 1 && hit > 0;
					bad |= st > 1 && hit > 0;
				}
				if (standing.size() >= 2) withTwoStanding++;
				if (any) anyJoined++;
				if (size == 1) {
					oneCell++;
					if (any) oneCellJoined++;
				}
				if (bad) {
					standingJoined++;
					if (first == null) first = "seed " + seed + " hit " + shot + " (" + size + " a side at " + x + " " + y + " " + z + ")";
				}
				if (shot % 4 == 0 && necksOnly(d, pool1) != null) notNecks++;
			}
		}
		System.out.println("INFO battle damage: " + hits + " hits that open a way between two or more rooms; two or more of the rooms standing in " + withTwoStanding + "; rooms made one pool in " + anyJoined
				+ " (single cells: " + oneCellJoined + " of " + oneCell + "); two standing rooms made one pool in " + standingJoined + (first == null ? "" : "; first " + first) + "; results with an opening that is no neck " + notNecks);
		AircCoreChecks.check(withTwoStanding >= 150 && standingJoined == 0,
				"4.4g12 a hit of 1 to 3 cells a side in a hull of decks (" + hits + " hits): two rooms that each stand against every flat opening onto them are never made one pool");
		AircCoreChecks.check(oneCell >= 40 && oneCellJoined == 0, "4.4g12 ... and a hit of a single cell never makes two rooms one pool (" + oneCell + " hits)");
		AircCoreChecks.check(notNecks == 0, "4.4g12 ... and every opening left between two pools of a damaged hull is a neck");
	}

	// ---------------------------------------------------------------- the rule at its thresholds

	/** Two box rooms either side of a wall across x, a hole w x h in it: two pools exactly when the hole is a neck for both. */
	static void neckRule() {
		int cases = 0, wrong = 0, necks = 0;
		String first = null;
		Random r = new Random(77);
		for (int k = 0; k < 600; k++) {
			int[] a = {2 + r.nextInt(7), 2 + r.nextInt(5), 2 + r.nextInt(12)}, b = {2 + r.nextInt(7), 2 + r.nextInt(5), 2 + r.nextInt(12)};
			if (k % 6 == 0) {
				// big rooms and big holes: the cap of 64
				a = new int[]{9 + r.nextInt(4), 9 + r.nextInt(3), 12};
				b = new int[]{9 + r.nextInt(4), a[1], 12};
			}
			int hy = Math.min(a[1], b[1]), hz = Math.min(a[2], b[2]);
			int h = 1 + r.nextInt(hy), w = 1 + r.nextInt(hz);
			Model m = new Model(a[0] + b[0] + 3, Math.max(a[1], b[1]) + 2, Math.max(a[2], b[2]) + 2).carve(1, 1, 1, 1 + a[0], 1 + a[1], 1 + a[2])
					.carve(2 + a[0], 1, 1, 2 + a[0] + b[0], 1 + b[1], 1 + b[2]);
			int y0 = 1 + r.nextInt(hy - h + 1), z0 = 1 + r.nextInt(hz - w + 1);
			m.door(1 + a[0], y0, z0, 2 + a[0], y0 + h, z0 + w);
			int t = w * h;
			int fa = Math.min(a[0] * a[1], Math.min(a[1] * a[2], a[0] * a[2])), fb = Math.min(b[0] * b[1], Math.min(b[1] * b[2], b[0] * b[2]));
			boolean neck = t <= AircSegmenter.NECK_MAX && 3 * t <= 2 * fa && 3 * t <= 2 * fb;
			AircTopology topo = AircSegmenter.run(m.grid());
			int[] got = areas(openings(m, m.pools(topo)));
			boolean ok = neck ? topo.pools() == 2 && got.length == 1 && got[0] == t : topo.pools() == 1;
			cases++;
			if (neck) necks++;
			if (!ok) {
				wrong++;
				if (first == null) first = "rooms " + Arrays.toString(a) + " and " + Arrays.toString(b) + ", hole " + w + " x " + h + ": pools " + topo.pools() + " openings " + Arrays.toString(got) + ", a neck: " + neck;
			}
		}
		System.out.println("INFO neck rule: " + cases + " pairs of rooms, " + necks + " with a neck; wrong " + wrong + (first == null ? "" : "; first " + first));
		AircCoreChecks.check(wrong == 0 && necks > 100 && cases - necks > 100,
				"4.4g7 two box rooms and a hole in the wall between them (600 pairs): two pools exactly when the hole is at most 64 cells and at most 2/3 of both rooms' smallest faces");
		// exactly at the thresholds: a face of 6 takes a hole of 4, not of 5; a hole of 64 is a neck, of 65 is not
		expectHole("a hole of 4 into a room whose smallest face is 6", new int[]{3, 2, 6}, new int[]{6, 4, 6}, 2, 2, true);
		expectHole("a hole of 5 into the same room", new int[]{3, 2, 6}, new int[]{6, 5, 6}, 1, 5, false);
		expectHole("a hole of 64 between two rooms 10 x 10 x 12", new int[]{10, 10, 12}, new int[]{10, 10, 12}, 8, 8, true);
		expectHole("a hole of 65 between two rooms 10 x 13 x 12", new int[]{10, 13, 12}, new int[]{10, 13, 12}, 13, 5, false);
	}

	static void expectHole(String name, int[] a, int[] b, int h, int w, boolean neck) {
		Model m = new Model(a[0] + b[0] + 3, Math.max(a[1], b[1]) + 2, Math.max(a[2], b[2]) + 2).carve(1, 1, 1, 1 + a[0], 1 + a[1], 1 + a[2])
				.carve(2 + a[0], 1, 1, 2 + a[0] + b[0], 1 + b[1], 1 + b[2]).door(1 + a[0], 1, 1, 2 + a[0], 1 + h, 1 + w);
		AircTopology t = AircSegmenter.run(m.grid());
		AircCoreChecks.check(t.pools() == (neck ? 2 : 1), "4.4g7 " + name + ": " + (neck ? "two pools" : "one pool"));
	}

	// ---------------------------------------------------------------- the same hull turned and mirrored

	static void orientations() {
		int models = 0, wrong = 0;
		String first = null;
		ArrayList<Model> all = new ArrayList<>(seen);
		// floor plans with doors, with stretches of wall taken away (a third and three fifths of the walls: the wide gaps are where a
		// tie on numbering would show), with two rooms sharing a doorway
		for (int seed = 0; seed < 300; seed++) all.add(planWithDoors(5000 + seed, 1 + seed % 2));
		for (int seed = 0; seed < 300; seed++) all.add(planWithGaps(9000 + seed, seed % 2 == 0 ? 0.3 : 0.6));
		for (int seed = 0; seed < 400; seed++) all.add(planWithSharedDoor(61000 + seed));
		for (Model m : all) {
			if (m == null) continue;
			long[] ref = null;
			models++;
			for (int o = 0; o < 8; o++) {
				Model tm = m.turned(o % 4, o >= 4);
				AircTopology t = AircSegmenter.run(tm.grid());
				long[] sig = signature(tm, t);
				if (ref == null) ref = sig;
				else if (!Arrays.equals(ref, sig)) {
					wrong++;
					if (first == null) first = "model " + (models - 1) + " orientation " + o + ": " + Arrays.toString(sig) + " against " + Arrays.toString(ref);
					break;
				}
			}
		}
		System.out.println("INFO orientations: " + models + " models x 8; differing " + wrong + (first == null ? "" : "; first " + first));
		AircCoreChecks.check(wrong == 0, "4.4g8 " + models + " models turned by quarter turns and mirrored (8 ways): the same number of pools, the same rooms kept whole and apart, the same openings");
	}

	/**
	 * Number of pools, the rooms told apart by the doorways with how many are cut or joined, the openings' areas in order. Not the
	 * volumes: which of two like pools gets the cells of the opening between them is settled by their numbers.
	 */
	static long[] signature(Model m, AircTopology t) {
		int[] pool = m.pools(t), open = areas(openings(m, pool)), j = judge(m, pool);
		long[] s = new long[4 + open.length];
		s[0] = t.pools();
		for (int i = 0; i < 3; i++) s[1 + i] = j[i];
		for (int i = 0; i < open.length; i++) s[4 + i] = open[i];
		return s;
	}

	// ---------------------------------------------------------------- every opening of the result, checked by brute force

	/** Caves: boxes carved at random out of a solid block (the shapes the floor plans do not make). */
	static Model cave(long seed) {
		Random r = new Random(seed);
		int X = 20 + r.nextInt(12), Y = 8 + r.nextInt(6), Z = 14 + r.nextInt(10);
		Model m = new Model(X, Y, Z);
		for (int k = 0; k < 26; k++) {
			int x = 1 + r.nextInt(X - 2), y = 1 + r.nextInt(Y - 2), z = 1 + r.nextInt(Z - 2);
			int axis = r.nextInt(3), len = 2 + r.nextInt(14);
			m.carve(x, y, z, Math.min(X - 1, x + (axis == 0 ? len : 1 + r.nextInt(4))), Math.min(Y - 1, y + (axis == 1 ? len : 1 + r.nextInt(3))),
					Math.min(Z - 1, z + (axis == 2 ? len : 1 + r.nextInt(4))));
		}
		return m;
	}

	/** Noise: every cell inside the shell solid or free at random. */
	static Model noise(long seed, double solid) {
		Random r = new Random(seed);
		Model m = new Model(24, 12, 24);
		for (int y = 1; y < 11; y++) for (int z = 1; z < 23; z++) for (int x = 1; x < 23; x++) m.solid[m.i(x, y, z)] = r.nextDouble() < solid;
		return m;
	}

	static void oracle() {
		int models = 0, wrong = 0, openings = 0;
		String first = null;
		ArrayList<Model> all = new ArrayList<>(seen);
		for (int seed = 0; seed < 100; seed++) all.add(seed % 2 == 0 ? planWithDoors(5000 + seed, 2) : planWithGaps(9000 + seed, 0.4));
		for (int seed = 0; seed < 150; seed++) all.add(cave(31000 + seed));
		for (int seed = 0; seed < 12; seed++) all.add(noise(800 + seed, 0.15 + 0.07 * seed));
		for (Model m : all) {
			AircTopology t = AircSegmenter.run(m.grid());
			int[] pool = m.pools(t);
			openings += openings(m, pool).size();
			String bad = necksOnly(m, pool);
			models++;
			if (bad != null) {
				wrong++;
				if (first == null) first = "model " + (models - 1) + ": " + bad;
			}
		}
		System.out.println("INFO brute-force check of the openings: " + models + " models, " + openings + " openings; wrong " + wrong + (first == null ? "" : "; first " + first));
		AircCoreChecks.check(wrong == 0 && openings > 400, "4.4g9 every opening left between two pools (hand-made layouts, floor plans, 150 random caves, 12 blocks of noise) is at most 64 cells with a box 1.5 times as wide on both sides");
	}

	// ---------------------------------------------------------------- the job in small calls

	/**
	 * Every hand-made layout, floor plans, caves and noise: the job done in calls of 1, 2, 3, 17 and 257 cells, of no cells or fewer,
	 * and of a random size each call ends, and gives what one call gives.
	 */
	static void sliced() {
		ArrayList<Model> all = new ArrayList<>(seen);
		for (int seed = 0; seed < 16; seed++) all.add(seed % 2 == 0 ? planWithGaps(9000 + seed, 0.4) : cave(31000 + seed));
		for (int seed = 0; seed < 6; seed++) all.add(noise(800 + seed, 0.2 + 0.1 * seed));
		Random r = new Random(5);
		int runs = 0, wrong = 0;
		String first = null;
		long[] budgets = {1, 2, 3, 17, 257, 0, -5};
		for (int k = 0; k < all.size(); k++) {
			AircGrid g = all.get(k).grid();
			AircTopology whole = AircSegmenter.run(g);
			// the smallest budgets on every model would take minutes: all of them on the small ones, two on the others
			for (int b = 0; b <= budgets.length; b++) {
				if (g.cells() > 30000 && b != 3 && b != budgets.length && b != k % 3) continue;
				AircSegmenter s = new AircSegmenter(g);
				long calls = 0, cap = 400L * g.cells() + 100000;
				boolean done = false;
				while (!done && calls++ < cap) done = s.step(b < budgets.length ? budgets[b] : 1 + r.nextInt(r.nextBoolean() ? 4 : 3000));
				runs++;
				boolean ok = done && AircCoreChecks.same(whole, s.result());
				if (!ok) {
					wrong++;
					if (first == null) first = "model " + k + " budget " + (b < budgets.length ? budgets[b] : -99) + (done ? ": differs" : ": no end after " + calls + " calls in stage " + s.phase());
				}
			}
		}
		System.out.println("INFO small calls: " + runs + " runs over " + all.size() + " models; wrong " + wrong + (first == null ? "" : "; first " + first));
		AircCoreChecks.check(wrong == 0 && runs > 200, "4.6 every layout of 4.4g5, floor plans, caves and noise in calls of 1, 2, 3, 17, 257 cells, none, and random sizes: each ends and gives what one call gives");
	}

	// ---------------------------------------------------------------- awkward geometry: the work stays linear

	/** A shaft filled with crossed beams: air slots along x on even layers, along z on odd ones. */
	static Model lattice(int layers, int slots) {
		int w = 2 * slots + 1;
		Model m = new Model(w + 2, layers + 2, w + 2);
		for (int y = 0; y < layers; y++) for (int k = 0; k < slots; k++) {
			if (y % 2 == 0) m.carve(1, 1 + y, 1 + 2 * k, 1 + w, 2 + y, 2 + 2 * k);
			else m.carve(1 + 2 * k, 1 + y, 1, 2 + 2 * k, 2 + y, 1 + w);
		}
		return m;
	}

	static void awkward() {
		double worst = 0;
		String which = "";
		ArrayList<Model> all = new ArrayList<>();
		for (int layers : new int[]{9, 17, 20, 28, 40, 60}) for (int slots : new int[]{2, 3, 5}) all.add(lattice(layers, slots));
		for (int seed = 0; seed < 12; seed++) all.add(noise(800 + seed, 0.15 + 0.07 * seed));
		for (int seed = 0; seed < 40; seed++) all.add(cave(31000 + seed));
		long t0 = System.nanoTime();
		for (int k = 0; k < all.size(); k++) {
			AircGrid g = all.get(k).grid();
			AircSegmenter s = new AircSegmenter(g);
			while (!s.step(1000)) {
				// in small calls, as the game would
			}
			double perCell = s.work() / (double) g.cells();
			if (perCell > worst) {
				worst = perCell;
				which = "model " + k + " (" + g.cells() + " cells, " + s.result().interiorCells + " interior)";
			}
		}
		double seconds = (System.nanoTime() - t0) / 1.0e9;
		System.out.println("INFO awkward geometry (crossed beams of 9 to 60 layers, noise, caves): " + all.size() + " models in " + seconds + " s; most work a cell " + worst + " at " + which);
		AircCoreChecks.check(worst <= 150 && seconds < 20, "4.4g10 crossed beams of up to 60 layers, noise and caves: the work is at most 150 a grid cell and all of it takes seconds (no stage blows up)");
	}
}
