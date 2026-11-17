package com.yourname.radaraddon.limb;

import java.util.ArrayList;
import java.util.List;

/**
 * LIMB-1 (user 11-16 「先大概做一条 手指结构 3 个关节 4 段（每段一个方块）」), LIMB-2 (「1x1 2x2 3x3 5x5 面积的铰链」):
 * how one limb is laid out in front of its base. Limb coordinates ({@link LimbCells}): k along the base's facing, a to
 * the right, b up; the base's line is a = b = 0.
 * <ul>
 *   <li>Segment 0: the cells on the line before the first hinge; they stay where they are, fixed to the base.</li>
 *   <li>A hinge starts where the line meets a hinge cell: the whole n x n x n hinge must be there (its first slice on
 *       that cell, every cell of it present, facing the limb's way). It is the next moving segment's pivot and moves with
 *       it.</li>
 *   <li>That segment: the hinge's cells plus every block in the hinge's n x n cross-section (its prism) in the slices
 *       after it, up to the slice where the line meets the next hinge. A slice of the prism with no block ends the limb
 *       (as does air, another limb base or a block that cannot move: {@link #END}).</li>
 *   <li>Limits: {@link #MAX_JOINTS} hinges; {@link #MAX_CELLS} slices per cell of the largest hinge so far (16 for a
 *       limb of 1x1 hinges, 80 with a 5x5); {@link #MAX_BLOCKS} moving blocks.</li>
 * </ul>
 * Pure (no game classes): the offline test runs this. Top-level class.
 */
public final class LimbChain {
	/** Cell kinds handed in by the assembler. */
	public static final int END = 0, BLOCK = 1, JOINT = 2, BAD_JOINT = 3;
	/** Error codes ({@link #OK} = laid out). */
	public static final int OK = 0, NO_JOINT = 1, JOINT_AXIS = 2, TOO_MANY_JOINTS = 3, TOO_LONG = 4, BROKEN_HINGE = 5,
			JOINT_OFF_LINE = 6, TOO_MANY_BLOCKS = 7;
	/** Slices per cell of the largest hinge, hinges in one limb, moving blocks in one limb. */
	public static final int MAX_CELLS = 16, MAX_JOINTS = 6, MAX_BLOCKS = 4096;

	/** {@code error} (with the slice it is at, 1-based; 0 = none). */
	public final int error, errorAt;
	/** First slice of hinge j (its distance from the base, in cells). */
	public final int[] joints;
	/** Hinge j: {k0, a0, b0, n} - its first, rightmost-left, lowest cell (limb coordinates) and its size. */
	public final int[][] hinges;
	/** Cells on the base's line of moving segment j (its hinge's first), in order. */
	public final List<int[]> segments;
	/** Every cell {k, a, b} of moving segment j (its hinge's first). */
	public final List<int[][]> cells;
	/** Cells on the line of segment 0 (fixed, stays in the world). */
	public final int[] fixed;

	private LimbChain(int error, int errorAt, int[][] hinges, List<int[]> segments, List<int[][]> cells, int[] fixed) {
		this.error = error;
		this.errorAt = errorAt;
		this.hinges = hinges;
		this.joints = new int[hinges.length];
		for (int j = 0; j < hinges.length; j++) {
			joints[j] = hinges[j][0];
		}
		this.segments = segments;
		this.cells = cells;
		this.fixed = fixed;
	}

	public boolean ok() {
		return error == OK;
	}

	/** LIMB-1 form: {@code cells[k]} = kind of cell k + 1 on the line (a shorter array ends the chain); joints are 1x1. */
	public static LimbChain parse(int[] line) {
		return parse(new LimbLineCells(line));
	}

	public static LimbChain parse(LimbCells c) {
		List<Integer> fixed = new ArrayList<>();
		List<int[]> hinges = new ArrayList<>();
		List<int[]> line = new ArrayList<>();
		List<int[][]> cells = new ArrayList<>();
		int maxN = 1, total = 0, k = 1;
		// segment 0: the line up to the first hinge
		while (true) {
			int kind = c.kind(k, 0, 0);
			if (kind == END) {
				return fail(NO_JOINT, 0);
			}
			if (k > MAX_CELLS * maxN) {
				return fail(TOO_LONG, k);
			}
			if (kind == BAD_JOINT) {
				return fail(JOINT_AXIS, k);
			}
			if (kind == JOINT) {
				break;
			}
			fixed.add(k++);
		}
		// moving segments: at slice k the line meets a hinge
		while (true) {
			if (hinges.size() >= MAX_JOINTS) {
				return fail(TOO_MANY_JOINTS, k);
			}
			int[] h = c.hinge(k, 0, 0);
			if (h == null || !LimbHingeShape.isSize(h[0]) || h[1] != 0) {
				return fail(BROKEN_HINGE, k);
			}
			int n = h[0], a0 = -h[2], b0 = -h[3];
			maxN = Math.max(maxN, n);
			if (k + n - 1 > MAX_CELLS * maxN) {
				return fail(TOO_LONG, MAX_CELLS * maxN + 1);
			}
			List<int[]> seg = new ArrayList<>();
			List<Integer> segLine = new ArrayList<>();
			for (int ik = 0; ik < n; ik++) {
				for (int ia = 0; ia < n; ia++) {
					for (int ib = 0; ib < n; ib++) {
						int kk = k + ik, aa = a0 + ia, bb = b0 + ib;
						int[] hh = c.hinge(kk, aa, bb);
						if (c.kind(kk, aa, bb) != JOINT || hh == null || hh[0] != n || hh[1] != ik || hh[2] != ia || hh[3] != ib) {
							return fail(c.kind(kk, aa, bb) == BAD_JOINT ? JOINT_AXIS : BROKEN_HINGE, kk);
						}
						seg.add(new int[] {kk, aa, bb});
						if (aa == 0 && bb == 0) {
							segLine.add(kk);
						}
					}
				}
			}
			hinges.add(new int[] {k, a0, b0, n, h.length > 4 ? h[4] : 0});   // R3e: [4] wide-angle joint
			int next = -1;
			for (int s = k + n; ; s++) {
				int lk = c.kind(s, 0, 0);
				if (lk == BAD_JOINT) {
					return fail(JOINT_AXIS, s);
				}
				if (lk == JOINT) {
					next = s;
					break;
				}
				boolean any = false;
				for (int ia = 0; ia < n; ia++) {
					for (int ib = 0; ib < n; ib++) {
						int kind = c.kind(s, a0 + ia, b0 + ib);
						if (kind == JOINT || kind == BAD_JOINT) {
							return fail(JOINT_OFF_LINE, s);
						}
						if (kind == BLOCK) {
							any = true;
							seg.add(new int[] {s, a0 + ia, b0 + ib});
							if (a0 + ia == 0 && b0 + ib == 0) {
								segLine.add(s);
							}
						}
					}
				}
				if (!any) {
					break;
				}
				if (s > MAX_CELLS * maxN) {
					return fail(TOO_LONG, s);
				}
				if (total + seg.size() > MAX_BLOCKS) {
					return fail(TOO_MANY_BLOCKS, s);
				}
			}
			total += seg.size();
			if (total > MAX_BLOCKS) {
				return fail(TOO_MANY_BLOCKS, k);
			}
			cells.add(seg.toArray(new int[0][]));
			line.add(segLine.stream().mapToInt(Integer::intValue).toArray());
			if (next < 0) {
				break;
			}
			if (next > MAX_CELLS * maxN) {
				return fail(TOO_LONG, next);
			}
			k = next;
		}
		return new LimbChain(OK, 0, hinges.toArray(new int[0][]), line, cells, fixed.stream().mapToInt(Integer::intValue).toArray());
	}

	private static LimbChain fail(int error, int at) {
		return new LimbChain(error, at, new int[0][], List.of(), List.of(), new int[0]);
	}
}
