package com.yourname.radaraddon.limb;

import java.util.ArrayList;
import java.util.List;

/**
 * LIMB-1 (user 11-16 「先大概做一条 手指结构 3 个关节 4 段（每段一个方块）」): how one limb is laid out along its base's
 * facing. Cells 1, 2, ... in front of the base: a joint block starts a new moving segment (the joint is that segment's
 * pivot and moves with it); any other block belongs to the segment it follows; the chain ends at the first cell that is
 * {@link #END} (air, another limb base, a block that cannot move). The blocks before the first joint (segment 0) stay
 * where they are, fixed to the base. Pure (no game classes): the offline test runs this. Top-level class.
 */
public final class LimbChain {
	/** Cell kinds handed in by the assembler. */
	public static final int END = 0, BLOCK = 1, JOINT = 2, BAD_JOINT = 3;
	/** Error codes ({@link #OK} = laid out). */
	public static final int OK = 0, NO_JOINT = 1, JOINT_AXIS = 2, TOO_MANY_JOINTS = 3, TOO_LONG = 4;
	/** Most cells looked at in front of the base, most joints in one limb. */
	public static final int MAX_CELLS = 16, MAX_JOINTS = 6;

	/** {@code error} (with the cell it is at, 1-based; 0 = none), the joint cells, every moving segment's cells (joint first). */
	public final int error, errorAt;
	/** Distance of joint j (0-based) from the base, in cells. */
	public final int[] joints;
	/** Cells of moving segment j (its joint first), in order. */
	public final List<int[]> segments;
	/** Cells of segment 0 (fixed, stays in the world). */
	public final int[] fixed;

	private LimbChain(int error, int errorAt, int[] joints, List<int[]> segments, int[] fixed) {
		this.error = error;
		this.errorAt = errorAt;
		this.joints = joints;
		this.segments = segments;
		this.fixed = fixed;
	}

	public boolean ok() {
		return error == OK;
	}

	/** Lays out {@code cells[k]} = kind of cell k + 1 in front of the base (a shorter array ends the chain). */
	public static LimbChain parse(int[] cells) {
		List<Integer> fixed = new ArrayList<>();
		List<Integer> joints = new ArrayList<>();
		List<List<Integer>> segs = new ArrayList<>();
		int n = Math.min(cells.length, MAX_CELLS);
		int k = 0;
		for (; k < n; k++) {
			int c = cells[k], at = k + 1;
			if (c == END) {
				break;
			}
			if (c == BAD_JOINT) {
				return fail(JOINT_AXIS, at);
			}
			if (c == JOINT) {
				if (joints.size() >= MAX_JOINTS) {
					return fail(TOO_MANY_JOINTS, at);
				}
				joints.add(at);
				List<Integer> s = new ArrayList<>();
				s.add(at);
				segs.add(s);
			} else if (segs.isEmpty()) {
				fixed.add(at);
			} else {
				segs.get(segs.size() - 1).add(at);
			}
		}
		if (k == n && n == MAX_CELLS && cells.length > MAX_CELLS && cells[MAX_CELLS] != END) {
			return fail(TOO_LONG, MAX_CELLS + 1);
		}
		if (joints.isEmpty()) {
			return fail(NO_JOINT, 0);
		}
		List<int[]> out = new ArrayList<>();
		for (List<Integer> s : segs) {
			out.add(s.stream().mapToInt(Integer::intValue).toArray());
		}
		return new LimbChain(OK, 0, joints.stream().mapToInt(Integer::intValue).toArray(), out,
				fixed.stream().mapToInt(Integer::intValue).toArray());
	}

	private static LimbChain fail(int error, int at) {
		return new LimbChain(error, at, new int[0], List.of(), new int[0]);
	}
}
