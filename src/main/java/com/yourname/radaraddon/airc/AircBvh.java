package com.yourname.radaraddon.airc;

import java.util.Arrays;

/**
 * AIRC: a bounding-volume tree over the hull's envelope boxes (solid and interior cells merged into boxes), for the displaced volume:
 * a node wholly under the sea adds its stored volume and first moments, a node wholly above is skipped, only the boxes the sea surface
 * cuts go through {@link AircClip}. Median split on the longest axis, at most {@link #LEAF} boxes a leaf. Immutable, top-level.
 */
public final class AircBvh {
	public static final int LEAF = 4;
	private final int nodes;
	private final double[] min, max, mom;
	private final double[] vol;
	/** child[2n] = left node, child[2n+1] = right node; a leaf has child[2n] = -(first box + 1), child[2n+1] = its box count. */
	private final int[] child;
	private final int[] box;
	private final int boxes;

	public AircBvh(AircBox[] envelope) {
		boxes = envelope.length;
		box = new int[boxes * 6];
		int cap = Math.max(1, 2 * boxes);
		min = new double[cap * 3];
		max = new double[cap * 3];
		mom = new double[cap * 3];
		vol = new double[cap];
		child = new int[cap * 2];
		int[] order = new int[boxes];
		for (int i = 0; i < boxes; i++) order[i] = i;
		int[] count = {0}, placed = {0};
		if (boxes > 0) build(envelope, order, new long[boxes], 0, boxes, count, placed);
		nodes = count[0];
	}

	private int build(AircBox[] env, int[] order, long[] keys, int from, int to, int[] count, int[] placed) {
		int node = count[0]++;
		double x0 = Double.MAX_VALUE, y0 = Double.MAX_VALUE, z0 = Double.MAX_VALUE, x1 = -Double.MAX_VALUE, y1 = -Double.MAX_VALUE, z1 = -Double.MAX_VALUE;
		double v = 0, mx = 0, my = 0, mz = 0;
		for (int i = from; i < to; i++) {
			AircBox b = env[order[i]];
			x0 = Math.min(x0, b.x0);
			y0 = Math.min(y0, b.y0);
			z0 = Math.min(z0, b.z0);
			x1 = Math.max(x1, b.x1);
			y1 = Math.max(y1, b.y1);
			z1 = Math.max(z1, b.z1);
			double bv = b.volume();
			v += bv;
			mx += bv * 0.5 * (b.x0 + b.x1);
			my += bv * 0.5 * (b.y0 + b.y1);
			mz += bv * 0.5 * (b.z0 + b.z1);
		}
		min[node * 3] = x0;
		min[node * 3 + 1] = y0;
		min[node * 3 + 2] = z0;
		max[node * 3] = x1;
		max[node * 3 + 1] = y1;
		max[node * 3 + 2] = z1;
		vol[node] = v;
		mom[node * 3] = mx;
		mom[node * 3 + 1] = my;
		mom[node * 3 + 2] = mz;
		if (to - from <= LEAF) {
			int first = placed[0];
			for (int i = from; i < to; i++) {
				AircBox b = env[order[i]];
				int o = placed[0]++ * 6;
				box[o] = b.x0;
				box[o + 1] = b.y0;
				box[o + 2] = b.z0;
				box[o + 3] = b.x1;
				box[o + 4] = b.y1;
				box[o + 5] = b.z1;
			}
			child[node * 2] = -(first + 1);
			child[node * 2 + 1] = to - from;
			return node;
		}
		double dx = x1 - x0, dy = y1 - y0, dz = z1 - z0;
		int axis = dx >= dy && dx >= dz ? 0 : dy >= dz ? 1 : 2;
		// order by the box centre along the longest axis, ties by index: (centre * 2) in the high half of a long, the index in the low
		for (int i = from; i < to; i++) {
			AircBox b = env[order[i]];
			long c = axis == 0 ? b.x0 + b.x1 : axis == 1 ? b.y0 + b.y1 : b.z0 + b.z1;
			keys[i] = (c << 32) | order[i];
		}
		Arrays.sort(keys, from, to);
		for (int i = from; i < to; i++) order[i] = (int) keys[i];
		int mid = (from + to) >>> 1;
		int l = build(env, order, keys, from, mid, count, placed);
		int r = build(env, order, keys, mid, to, count, placed);
		child[node * 2] = l;
		child[node * 2 + 1] = r;
		return node;
	}

	public int boxCount() {
		return boxes;
	}

	public int nodeCount() {
		return nodes;
	}

	public double totalVolume() {
		return nodes == 0 ? 0 : vol[0];
	}

	/** The first moments of the whole envelope (grid coordinates). */
	public double totalMoment(int axis) {
		return nodes == 0 ? 0 : mom[axis];
	}

	/**
	 * The envelope under the sea surface of the pose: out[VOL] and out[MX..MZ] (grid coordinates) as {@link AircClip}'s slots, and
	 * out[AREA] = the area of the sea surface inside the envelope (the waterplane; the slope of the volume as the hull sinks). Returns
	 * the number of boxes that had to be cut (for the benchmarks). scratch needs {@link AircClip#SLOTS}, stack 64.
	 */
	public int submerged(AircPose p, double[] out, double[] scratch, int[] stack) {
		double ux = p.ux, uy = p.uy, uz = p.uz, h0 = p.h0;
		double v = 0, mx = 0, my = 0, mz = 0, area = 0;
		int cut = 0, sp = 0;
		if (nodes > 0) stack[sp++] = 0;
		while (sp > 0) {
			int n = stack[--sp], o = n * 3;
			double lo = h0 + (ux >= 0 ? ux * min[o] : ux * max[o]) + (uy >= 0 ? uy * min[o + 1] : uy * max[o + 1]) + (uz >= 0 ? uz * min[o + 2] : uz * max[o + 2]);
			if (lo >= 0) continue;
			double hi = h0 + (ux >= 0 ? ux * max[o] : ux * min[o]) + (uy >= 0 ? uy * max[o + 1] : uy * min[o + 1]) + (uz >= 0 ? uz * max[o + 2] : uz * min[o + 2]);
			if (hi <= 0) {
				v += vol[n];
				mx += mom[o];
				my += mom[o + 1];
				mz += mom[o + 2];
				continue;
			}
			int c = child[n * 2];
			if (c >= 0) {
				stack[sp++] = c;
				stack[sp++] = child[n * 2 + 1];
				continue;
			}
			int first = -c - 1, cnt = child[n * 2 + 1];
			for (int i = first; i < first + cnt; i++) {
				int bo = i * 6;
				double bx0 = box[bo], by0 = box[bo + 1], bz0 = box[bo + 2], sx = box[bo + 3] - bx0, sy = box[bo + 4] - by0, sz = box[bo + 5] - bz0;
				double blo = h0 + ux * (ux >= 0 ? bx0 : bx0 + sx) + uy * (uy >= 0 ? by0 : by0 + sy) + uz * (uz >= 0 ? bz0 : bz0 + sz);
				if (blo >= 0) continue;
				AircClip.signed(sx, sy, sz, ux, uy, uz, -blo, scratch);
				cut++;
				double bv = scratch[AircClip.VOL];
				area += scratch[AircClip.AREA];
				v += bv;
				mx += bv * bx0 + scratch[AircClip.MX];
				my += bv * by0 + scratch[AircClip.MY];
				mz += bv * bz0 + scratch[AircClip.MZ];
			}
		}
		out[AircClip.VOL] = v;
		out[AircClip.MX] = mx;
		out[AircClip.MY] = my;
		out[AircClip.MZ] = mz;
		out[AircClip.AREA] = area;
		return cut;
	}
}
