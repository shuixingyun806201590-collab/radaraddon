package com.yourname.radaraddon.crane.rig;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * RIG-1 (PL-013 flat crane): splits the blocks of one assembled crane into rigid parts at its joint blocks, in memory,
 * once - no per-level world search (the old architecture's silent failures). Plain Java, no game classes: the offline
 * test runs exactly this. Positions are packed like Minecraft's {@code BlockPos.asLong}; facings use Minecraft's
 * {@code Direction} order (0 down, 1 up, 2 north, 3 south, 4 west, 5 east).
 * <ul>
 *   <li>Joints and their cut faces (as {@code OrdinanceTelNestOps.cutFace}): a luff hinge its FACING, a telescopic boom
 *       tip (the front-most section) its FACING, a boom head with a hook below it down.</li>
 *   <li>A reversed boom (built before 0a03f46c: the tip faces the joint that carries it) is turned round first.</li>
 *   <li>Joints are cut nearest first (graph distance from the seed; ties by position): the child part is what is
 *       connected to the cell across the cut face, inside the joint's own part, in the half-space in front of the cut,
 *       not through the joint.</li>
 *   <li>Pivots as the old architecture, so the art lines up: base part = the seed; luff part = the hinge itself (its
 *       pin, TK-005); slide part = the cell in front of the tip; hook part = the cell below the head.</li>
 *   <li>Known limit (as the old peelInFront): tower blocks in front of a hinge's cut plane that touch the boom go with
 *       the boom.</li>
 *   <li>GAN-1 (PL-015 gantry): a trolley block rides the girder cell on its {@code side}; unlike the other joints the
 *       trolley block goes with its part - the only joint that does (the girder cell is the "joint" of the cut), pivot =
 *       the trolley block. It travels along its FACING both ways, as far as every cell it rests on stays over its parent
 *       part and none runs into a parent cell (a leg, a post: {@link #trolleyLimits}). A trolley whose side would take
 *       the parent's pivot (built against the tower / a leg) is refused (JOINT_TAKEN).</li>
 * </ul>
 * Inner crane bases / ordinance_tel blocks are classified PLAIN by the caller (no second slew level). Top-level class.
 */
public final class CraneRigLayout {
	private CraneRigLayout() {}

	public static final int PLAIN = 0, HINGE = 2, TIP = 3, SECTION = 4, HEAD_HOOK = 5, TROLLEY_BLOCK = 6;
	/** Part kinds: the base part turns about the base axis, then luff / slide / hoist; GAN-1 trolley (appended). */
	public static final int ROOT = 0, LUFF = 1, SLIDE = 2, HOIST = 3, TROLLEY = 4;
	/** GAN-2: a gantry base's root - the whole crane moves along the base's (horizontal) facing (appended). */
	public static final int TRAVEL = 5;
	/** GAN-1: farthest a trolley travels either way (blocks). */
	public static final int MAX_TROLLEY = 64;
	/** GAN-2: farthest a gantry travels from where it was assembled (blocks). */
	public static final int MAX_TRAVEL = 128;
	public static final int MAX_PARTS = 8;
	/** Longest boom (TelescopicBoomMath.MAX_SECTIONS). */
	public static final int MAX_SECTIONS = 16;

	public static final int OK = 0, NO_STRUCTURE = 1, EMPTY_JOINT = 2, TOO_MANY_PARTS = 3, JOINT_TAKEN = 4;
	/** BOOM-LEN (user 11-12 "接不到 4 节以上"): a boom longer than MAX_SECTIONS - said so, never cut short silently. */
	public static final int BOOM_TOO_LONG = 5;

	static final int[][] DIR = {{0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}};

	/**
	 * A block of the crane: kind and FACING (meaningful for hinge, tip, section, trolley); a trolley's {@code side}: the
	 * face toward the girder it rides (0 down: on top of it, 1 up: under it). Mutable only while laying out.
	 */
	public static final class Node {
		public int kind;
		public int facing;
		public int side;

		public Node(int kind, int facing) {
			this(kind, facing, 0);
		}

		public Node(int kind, int facing, int side) {
			this.kind = kind;
			this.facing = facing;
			this.side = side;
		}
	}

	/** One rigid part. */
	public static final class Part {
		public final int index;
		/** Parent part index (-1 for the base part). */
		public final int parent;
		/** ROOT, LUFF, SLIDE, HOIST or TROLLEY. */
		public final int kind;
		/** The joint block (in the parent), its cut face, and this part's pivot (luff: the hinge; else the cell across the cut). */
		public final long joint;
		public final int cut;
		public final long pivot;
		/**
		 * LUFF: turn axis (0 x, 1 y, 2 z); ROOT: the base axis; SLIDE / TROLLEY: travel = cut; SLIDE: most slide
		 * (sections); TROLLEY: farthest ahead (along cut) - {@link #back} the farthest back (GAN-1).
		 */
		public final int axis;
		public int maxSlide;
		public int back;
		/** TROLLEY: the girder side (Node.side). */
		public int side;
		public final List<Long> blocks = new ArrayList<>();

		Part(int index, int parent, int kind, long joint, int cut, long pivot, int axis, int maxSlide) {
			this.index = index;
			this.parent = parent;
			this.kind = kind;
			this.joint = joint;
			this.cut = cut;
			this.pivot = pivot;
			this.axis = axis;
			this.maxSlide = maxSlide;
		}
	}

	public static final class Result {
		public int error = OK;
		/** EMPTY_JOINT / JOINT_TAKEN: the joint with nothing (or another part) in front of its cut face. */
		public long errorAt;
		public final List<Part> parts = new ArrayList<>();
		/** Sections turned round (reversed boom): their new FACING and whether each is now the tip. */
		public final Map<Long, int[]> turned = new HashMap<>();
	}

	/**
	 * Lay out the crane whose blocks are {@code nodes} (modified: reversed booms are turned round in place), assembled
	 * by a base at {@code base} facing {@code baseFacing}; the seed is the cell in front of the base.
	 */
	public static Result layout(Map<Long, Node> nodes, long base, int baseFacing) {
		return layout(nodes, base, baseFacing, ROOT);
	}

	/**
	 * GAN-2: {@code rootKind} ROOT (a crane base: the root slews) or TRAVEL (a gantry base: the root moves along
	 * {@code baseFacing}; its row gets maxSlide = MAX_TRAVEL and back = the near foot's length, {@link #footLength}).
	 */
	public static Result layout(Map<Long, Node> nodes, long base, int baseFacing, int rootKind) {
		Result r = new Result();
		long seed = offset(base, baseFacing, 1);
		if (nodes == null || nodes.isEmpty() || !nodes.containsKey(seed)) {
			r.error = NO_STRUCTURE;
			return r;
		}
		long tooLong = tooLongBoom(nodes);
		if (tooLong != Long.MIN_VALUE) {
			r.error = BOOM_TOO_LONG;
			r.errorAt = tooLong;
			return r;
		}
		turnReversed(nodes, base, r);
		Map<Long, Integer> dist = distances(nodes, seed);

		Map<Long, Integer> partOf = new HashMap<>();
		for (Long p : nodes.keySet()) {
			partOf.put(p, 0);
		}
		r.parts.add(new Part(0, -1, rootKind == TRAVEL ? TRAVEL : ROOT, base, baseFacing, seed, axisOf(baseFacing), 0));

		List<Long> joints = new ArrayList<>();
		for (Map.Entry<Long, Node> e : nodes.entrySet()) {
			int k = e.getValue().kind;
			if (k == HINGE || k == TIP || k == HEAD_HOOK || k == TROLLEY_BLOCK) {
				joints.add(e.getKey());
			}
		}
		joints.sort((a, b) -> {
			int c = Integer.compare(dist.getOrDefault(a, Integer.MAX_VALUE), dist.getOrDefault(b, Integer.MAX_VALUE));
			return c != 0 ? c : Long.compare(a, b);
		});
		for (long j : joints) {
			Node jn = nodes.get(j);
			int owner = partOf.get(j);
			if (jn.kind == TROLLEY_BLOCK) {
				// GAN-1: the girder cell under (over) the trolley is the cut's joint; the trolley block goes with its part
				long g = offset(j, jn.side, 1);
				if (!nodes.containsKey(g) || partOf.get(g) != owner) {
					r.error = nodes.containsKey(g) ? JOINT_TAKEN : EMPTY_JOINT;
					r.errorAt = j;
					return r;
				}
				List<Long> child = frontComponent(nodes, partOf, owner, g, opposite(jn.side), j);
				if (child.contains(r.parts.get(owner).pivot)) {
					// GAN-1 review 7: against the tower / a leg - the whole tower would ride the trolley
					r.error = JOINT_TAKEN;
					r.errorAt = j;
					return r;
				}
				if (r.parts.size() >= MAX_PARTS) {
					r.error = TOO_MANY_PARTS;
					return r;
				}
				int idx = r.parts.size();
				Part part = new Part(idx, owner, TROLLEY, j, jn.facing, j, axisOf(jn.facing), 0);
				part.side = jn.side;
				r.parts.add(part);
				for (long p : child) {
					partOf.put(p, idx);
				}
				continue;
			}
			int cut = cutFace(jn);
			long start = offset(j, cut, 1);
			if (!nodes.containsKey(start) || partOf.get(start) != owner) {
				r.error = nodes.containsKey(start) ? JOINT_TAKEN : EMPTY_JOINT;
				r.errorAt = j;
				return r;
			}
			List<Long> child = frontComponent(nodes, partOf, owner, j, cut, start);
			if (r.parts.size() >= MAX_PARTS) {
				r.error = TOO_MANY_PARTS;
				return r;
			}
			int idx = r.parts.size();
			int kind = jn.kind == HINGE ? LUFF : jn.kind == TIP ? SLIDE : HOIST;
			int axis = kind == LUFF ? luffAxis(cut) : axisOf(cut);
			int slide = kind == SLIDE ? sections(nodes, j, jn.facing) : 0;
			Part part = new Part(idx, owner, kind, j, cut, kind == LUFF ? j : start, axis, slide);
			r.parts.add(part);
			for (long p : child) {
				partOf.put(p, idx);
			}
		}
		for (Map.Entry<Long, Integer> e : partOf.entrySet()) {
			r.parts.get(e.getValue()).blocks.add(e.getKey());
		}
		for (Part p : r.parts) {
			Collections.sort(p.blocks);
		}
		if (r.parts.get(0).kind == TRAVEL) {
			r.parts.get(0).maxSlide = MAX_TRAVEL;
			r.parts.get(0).back = footLength(partOf, base, baseFacing);
		}
		for (Part p : r.parts) {
			if (p.kind == TROLLEY) {
				int[] lim = trolleyLimits(partOf, p.index, p.parent, p.side, p.cut, p.blocks);
				p.maxSlide = lim[0];
				p.back = lim[1];
			}
		}
		return r;
	}

	/**
	 * GAN-1: how far a trolley travels {ahead (along {@code facing}), back}, in blocks moved (the start cell not counted):
	 * every cell of it resting on its parent (the cell on {@code side} is the parent's) must stay over the parent - the
	 * least run of parent cells beyond each such cell, each way - and no cell of it may run into a parent cell (a leg, a
	 * post: review 1; the probe never sees the crane's own parts). At most MAX_TROLLEY; no resting cell: 0 / 0.
	 */
	static int[] trolleyLimits(Map<Long, Integer> partOf, int self, int parent, int side, int facing, List<Long> blocks) {
		int ahead = MAX_TROLLEY, back = MAX_TROLLEY;
		boolean any = false;
		for (long c : blocks) {
			ahead = Math.min(ahead, free(partOf, parent, c, facing));
			back = Math.min(back, free(partOf, parent, c, opposite(facing)));
			long under = offset(c, side, 1);
			Integer o = partOf.get(under);
			if (o == null || o != parent) {
				continue;
			}
			any = true;
			ahead = Math.min(ahead, run(partOf, parent, under, facing));
			back = Math.min(back, run(partOf, parent, under, opposite(facing)));
		}
		return any ? new int[] {ahead, back} : new int[] {0, 0};
	}

	/** GAN-1 review 1: steps {@code c} can move toward {@code facing} before entering a parent cell (at most MAX_TROLLEY). */
	static int free(Map<Long, Integer> partOf, int parent, long c, int facing) {
		for (int k = 1; k <= MAX_TROLLEY; k++) {
			Integer o = partOf.get(offset(c, facing, k));
			if (o != null && o == parent) {
				return k - 1;
			}
		}
		return MAX_TROLLEY;
	}

	/**
	 * GAN-2: the near foot - root cells in a row from the seed (the cell in front of the base) along the base's facing, at
	 * least 1 (the seed is the root's). The gantry may travel while the rail reaches under the foot's front cell.
	 */
	static int footLength(Map<Long, Integer> partOf, long base, int facing) {
		int n = 0;
		while (n < MAX_TRAVEL) {
			Integer o = partOf.get(offset(base, facing, n + 1));
			if (o == null || o != 0) {
				break;
			}
			n++;
		}
		return Math.max(1, n);
	}

	/** Parent cells in a row beyond {@code from} toward {@code facing} (at most MAX_TROLLEY). */
	static int run(Map<Long, Integer> partOf, int parent, long from, int facing) {
		int n = 0;
		while (n < MAX_TROLLEY) {
			Integer o = partOf.get(offset(from, facing, n + 1));
			if (o == null || o != parent) {
				break;
			}
			n++;
		}
		return n;
	}

	/** Cut face of a joint node. */
	static int cutFace(Node n) {
		return n.kind == HEAD_HOOK ? 0 : n.facing;
	}

	/** The child: connected to {@code start} inside part {@code owner}, strictly in front of the cut, never through the joint. */
	static List<Long> frontComponent(Map<Long, Node> nodes, Map<Long, Integer> partOf, int owner, long joint, int cut, long start) {
		int[] j = unpack(joint), d = DIR[cut];
		List<Long> out = new ArrayList<>();
		Set<Long> seen = new HashSet<>();
		ArrayDeque<Long> q = new ArrayDeque<>();
		q.add(start);
		seen.add(start);
		while (!q.isEmpty()) {
			long cur = q.removeFirst();
			out.add(cur);
			for (int f = 0; f < 6; f++) {
				long n = offset(cur, f, 1);
				if (n == joint || seen.contains(n) || !nodes.containsKey(n) || partOf.get(n) != owner) {
					continue;
				}
				int[] p = unpack(n);
				if ((p[0] - j[0]) * d[0] + (p[1] - j[1]) * d[1] + (p[2] - j[2]) * d[2] <= 0) {
					continue;
				}
				seen.add(n);
				q.add(n);
			}
		}
		return out;
	}

	/** A tip facing the joint that carries it (a hinge, or the base) is a reversed boom: turn the whole section chain round. */
	static void turnReversed(Map<Long, Node> nodes, long base, Result r) {
		for (Long t : new ArrayList<>(nodes.keySet())) {
			Node tip = nodes.get(t);
			if (tip.kind != TIP) {
				continue;
			}
			long front = offset(t, tip.facing, 1);
			Node fn = nodes.get(front);
			if (front != base && (fn == null || fn.kind != HINGE)) {
				continue;
			}
			int f = tip.facing;
			List<Long> chain = new ArrayList<>();
			for (long at = t; chain.size() < MAX_SECTIONS; at = offset(at, f, -1)) {
				Node n = nodes.get(at);
				if (n == null || (n.kind != TIP && n.kind != SECTION) || n.facing != f) {
					break;
				}
				chain.add(at);
			}
			int g = opposite(f);
			long newTip = chain.get(chain.size() - 1);
			for (long at : chain) {
				Node n = nodes.get(at);
				n.facing = g;
				n.kind = at == newTip ? TIP : SECTION;
				r.turned.put(at, new int[] {g, at == newTip ? 1 : 0});
			}
		}
	}

	/**
	 * BOOM-LEN: the tip of a boom with more than MAX_SECTIONS sections in a row (either way round), else Long.MIN_VALUE.
	 * Checked before a reversed boom is turned round (which would otherwise leave its far sections in the wrong part).
	 */
	static long tooLongBoom(Map<Long, Node> nodes) {
		for (Map.Entry<Long, Node> e : nodes.entrySet()) {
			Node tip = e.getValue();
			if (tip.kind != TIP) {
				continue;
			}
			int n = 1;
			while (n <= MAX_SECTIONS) {
				Node b = nodes.get(offset(e.getKey(), tip.facing, -n));
				if (b == null || (b.kind != SECTION && b.kind != TIP) || b.facing != tip.facing) {
					break;
				}
				n++;
			}
			if (n > MAX_SECTIONS) {
				return e.getKey();
			}
		}
		return Long.MIN_VALUE;
	}

	/** Sections of the boom ending at {@code tip}: the tip plus same-facing sections behind it (TelescopicBoomMath.chainLength). */
	static int sections(Map<Long, Node> nodes, long tip, int facing) {
		int n = 1;
		while (n < MAX_SECTIONS) {
			Node b = nodes.get(offset(tip, facing, -n));
			if (b == null || (b.kind != SECTION && b.kind != TIP) || b.facing != facing) {
				break;
			}
			n++;
		}
		return n;
	}

	static Map<Long, Integer> distances(Map<Long, Node> nodes, long seed) {
		Map<Long, Integer> d = new HashMap<>();
		ArrayDeque<Long> q = new ArrayDeque<>();
		d.put(seed, 0);
		q.add(seed);
		while (!q.isEmpty()) {
			long cur = q.removeFirst();
			int dc = d.get(cur);
			for (int f = 0; f < 6; f++) {
				long n = offset(cur, f, 1);
				if (nodes.containsKey(n) && !d.containsKey(n)) {
					d.put(n, dc + 1);
					q.add(n);
				}
			}
		}
		return d;
	}

	/** Axis index (0 x, 1 y, 2 z) of a facing. */
	public static int axisOf(int facing) {
		return facing <= 1 ? 1 : facing <= 3 ? 2 : 0;
	}

	/** Luff axis across a hinge's facing (OrdinanceTelNestOps.luffAxis: up / down → x, else the facing turned clockwise). */
	public static int luffAxis(int facing) {
		return facing <= 1 ? 0 : axisOf(facing) == 2 ? 0 : 2;
	}

	public static int opposite(int facing) {
		return facing ^ 1;
	}

	// ---- BlockPos.asLong packing (x 26 bits << 38, z 26 bits << 12, y 12 bits) ----

	public static long pack(int x, int y, int z) {
		return ((long) x & 0x3FFFFFFL) << 38 | ((long) y & 0xFFFL) | ((long) z & 0x3FFFFFFL) << 12;
	}

	public static int[] unpack(long p) {
		return new int[] {(int) (p << 0 >> 38), (int) (p << 52 >> 52), (int) (p << 26 >> 38)};
	}

	public static long offset(long p, int facing, int n) {
		int[] a = unpack(p);
		int[] d = DIR[facing];
		return pack(a[0] + d[0] * n, a[1] + d[1] * n, a[2] + d[2] * n);
	}
}
