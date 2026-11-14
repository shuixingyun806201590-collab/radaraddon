package com.yourname.radaraddon.vehicle.wheel;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/**
 * GT-1 巨型履带几何常量与坐标换算（art/track/giant.py 同值）。
 * 「沿 V 的格坐标」：方块 p 在方向 V 上占 [unitsMin, unitsMin + 1]（V 朝正轴 = 坐标、朝负轴 = −坐标 − 1）。
 */
public final class GiantGeom {
	/** 履带板厚 px、节距 px。 */
	public static final double T = 4.0, PITCH = 8.0;
	/** 负重轮静载压缩 m（= TRACK_GIANT 行程 × sag）。 */
	public static final double STATIC_COMP = 0.50 * 0.35;
	/** 识别时沿履带 / 上下最多找多远（格，从主动轮根格起）。 */
	public static final int SCAN_ALONG = 64, SCAN_UP = 12;

	private GiantGeom() {
	}

	public static int coord(BlockPos p, Direction.Axis axis) {
		return axis == Direction.Axis.X ? p.getX() : axis == Direction.Axis.Y ? p.getY() : p.getZ();
	}

	/** 方块 p 在方向 v 上的起点（格）。 */
	public static int unitsMin(BlockPos p, Direction v) {
		int c = coord(p, v.getAxis());
		return v.getAxisDirection() == Direction.AxisDirection.POSITIVE ? c : -c - 1;
	}

	/** 部件（根格 root、朝向 f、种类 k）在方向 v 上的最小起点（格）。 */
	public static int footMin(BlockPos root, Direction f, GiantKind k, Direction v) {
		int best = Integer.MAX_VALUE;
		for (int a : new int[]{0, k.along - 1})
			for (int c : new int[]{0, GiantKind.WIDTH - 1}) best = Math.min(best, unitsMin(root.relative(f, a).relative(GiantParts.lateral(f), c), v));
		return best;
	}

	/** 方向 v 上的格坐标 u（起点）→ 世界轴坐标（v 朝负轴时 = −u）。 */
	public static double worldOf(double u, Direction v) {
		return v.getAxisDirection() == Direction.AxisDirection.POSITIVE ? u : -u;
	}

	/** 画面横向 = up × 前向 d（右手系：模型 x → 横向、y → 上、z → d）。 */
	public static Direction lateralOf(Direction d) {
		return d.getCounterClockWise();
	}
}
