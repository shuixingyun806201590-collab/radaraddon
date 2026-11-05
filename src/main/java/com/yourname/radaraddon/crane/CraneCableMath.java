package com.yourname.radaraddon.crane;

import java.util.ArrayList;
import java.util.List;

/**
 * Crane cable auto-linking (PL-011, user 11-03: "a tall column with a sheave on top, another sheave at the boom's
 * front, and the steel cable links itself"). Pure: no Minecraft types, so tools/ai/test_crane_cable.py runs it.
 * <p>
 * Sheaves are given per level of a turret tree with their positions in the root's assembly frame (stable whatever the
 * current pose). Every sheave on a nested level links to the nearest sheave on one of its ancestor levels (its host,
 * the host's host, ... the root), so a sheave on the boom finds the one on the mast however deep the boom hangs.
 * Sheaves on the root are only ever targets.
 */
public final class CraneCableMath {

	/** Longest cable (blocks); farther pairs are not linked (a stray sheave across the ship is not a stay). */
	public static final double MAX_LENGTH = 48.0;
	/** Cable thickness (blocks) and the length of one drawn piece. */
	public static final double HALF_WIDTH = 0.045, PIECE = 1.0;

	private CraneCableMath() {}

	/**
	 * @param level  level index of each sheave (index into {@code parent})
	 * @param parent parent level of each level, -1 for the root
	 * @param pos    assembly-frame position of each sheave, {x, y, z}
	 * @return pairs {from, to}: from = a sheave on a nested level, to = the nearest sheave on one of its ancestors
	 */
	public static List<int[]> link(int[] level, int[] parent, int[][] pos) {
		List<int[]> out = new ArrayList<>();
		if (level == null || parent == null || pos == null) {
			return out;
		}
		for (int i = 0; i < level.length; i++) {
			int li = level[i];
			if (li < 0 || li >= parent.length || parent[li] < 0) {
				continue;
			}
			int best = -1;
			long bestD = Long.MAX_VALUE;
			for (int j = 0; j < level.length; j++) {
				if (j == i || !ancestor(parent, level[j], li)) {
					continue;
				}
				long d = dist2(pos[i], pos[j]);
				if (d < bestD) {
					bestD = d;
					best = j;
				}
			}
			if (best >= 0 && bestD <= (long) (MAX_LENGTH * MAX_LENGTH)) {
				out.add(new int[] {i, best});
			}
		}
		return out;
	}

	/** {@code a} is a strict ancestor level of {@code b}. */
	public static boolean ancestor(int[] parent, int a, int b) {
		if (a < 0 || b < 0 || a >= parent.length || b >= parent.length) {
			return false;
		}
		for (int at = parent[b], n = 0; at >= 0 && n <= parent.length; at = parent[at], n++) {
			if (at == a) {
				return true;
			}
		}
		return false;
	}

	static long dist2(int[] a, int[] b) {
		long dx = a[0] - b[0], dy = a[1] - b[1], dz = a[2] - b[2];
		return dx * dx + dy * dy + dz * dz;
	}

	/**
	 * Drum turns for a cable length (blocks) on a drum of {@code radius} blocks: the rope paid out over the drum's
	 * circumference. Only the change matters on screen (the renderer keeps the fraction), so a longer cable turns the
	 * drums one way and a shorter one back - the drums are seen to turn while luffing.
	 */
	public static double drumTurns(double length, double radius) {
		return radius <= 0 ? 0.0 : length / (2.0 * Math.PI * radius);
	}

	/** Pieces a cable of {@code length} is drawn in (one per block, at least one). */
	public static int pieces(double length) {
		return Math.max(1, (int) Math.ceil(length / PIECE - 1.0E-6));
	}
}
