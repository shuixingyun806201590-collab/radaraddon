package com.yourname.radaraddon.cannon.naval;

/**
 * 巨炮真多方块的截面几何（NG-P0/N4），纯函数、无 MC 依赖（javac 可测）。顶层类。
 * 每个巨炮炮段（身管/药室/螺闩）占炮轴上 1 格，外廓 3×3：轴向垂直平面里四周 8 格放不可见占位方块。
 * axis：0 = X，1 = Y，2 = Z。
 */
public final class NavalHullGeometry {

	public static final int RING = 8;

	private NavalHullGeometry() {}

	/** 炮轴为 axis 时，炮段四周 8 格的偏移 {dx,dy,dz}。 */
	public static int[][] ring(int axis) {
		int[][] out = new int[RING][];
		int n = 0;
		for (int a = -1; a <= 1; a++) {
			for (int b = -1; b <= 1; b++) {
				if (a == 0 && b == 0) {
					continue;
				}
				out[n++] = switch (axis) {
					case 0 -> new int[] {0, a, b};
					case 1 -> new int[] {a, 0, b};
					default -> new int[] {a, b, 0};
				};
			}
		}
		return out;
	}

	/** 偏移是否属于炮轴为 axis 的炮段截面环（即炮段是该占位格的主人候选）。 */
	public static boolean inRing(int dx, int dy, int dz, int axis) {
		if (Math.abs(dx) > 1 || Math.abs(dy) > 1 || Math.abs(dz) > 1 || (dx == 0 && dy == 0 && dz == 0)) {
			return false;
		}
		int along = axis == 0 ? dx : axis == 1 ? dy : dz;
		return along == 0;
	}

	/** 打掉一格占位，给主人炮段的 CBC 累伤量（8 格全掉 = 主人的破坏线 10×韧性）。 */
	public static int ownerDamage(double ownerToughness) {
		double t = Double.isFinite(ownerToughness) && ownerToughness > 0.0 ? ownerToughness : 1.0;
		return (int) Math.max(1L, (long) Math.ceil(10.0 * t / RING));
	}
}
