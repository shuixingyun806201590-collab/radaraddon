package com.yourname.radaraddon.vehicle.wheel;

import java.util.ArrayList;
import java.util.List;

/**
 * GT-1 R3 巨型履带推平软方块（用户 11-16「你找 mc 里面的地形 包括树木 你模拟一下能不能运行」；顶层类、纯 Java：主线程
 * {@link TrackHullSampler} 每 tick 照着拆，离线仿真 test_track_giant_terrain 同一份）。
 * <p>
 * 离线拿原版 1.20.1 真生成的森林 / 针叶林 / 草甸 / 丘陵开 728 t 的巨型履带车：原木照碾压规则碾得动，树叶把车卡死——树冠连成一片，沿车头
 * 远超碾压的最厚层数，整段不拆；车停了车体正面就不采（要 &gt; {@link TrackCrush#SPEED_MIN}），贴着树叶起步永远推不动；甲板顶从下面
 * 顶进树冠没有正面可碾；车轮把低处的树叶当地面爬上去、翻车。树叶是实心方块，游戏里同样如此。
 * <p>
 * 软方块（{@link #soft}：硬度 ≤ {@link #SOFT_MAX}、不是天然地形、没有方块实体、不是流体、不在保护区 / 别的船上 = 树叶、巨型蘑菇块、
 * 地毯、雪层……）只要落在车身（各边 {@link #MARGIN}）或运动方向前方 {@link #ahead} 的盒里就拆，不看速度 / 厚度（推土机）。原木、
 * 其他方块照旧走碾压规则。只给装着巨型履带的车（普通履带不变）。
 */
public final class TrackFoliage {
	/** 软方块硬度上限：树叶 0.2（原版 float 0.2f 变 double 是 0.2000000030，所以不能写 0.2）；下一档玻璃 0.3 不算。 */
	public static final double SOFT_MAX = 0.25;
	/** 车身外框各边多算这么多 m（贴着就拆，含脚下的灌木）。 */
	public static final double MARGIN = 0.4;
	/** 往前扫：base + 车速 × seconds，封顶 max（盖住车轮地形条带往前看的台阶辅助斜坡 ≈ 2.25 / 0.6 + 外形前伸）。 */
	public static final double AHEAD_BASE = 4.5, AHEAD_SECONDS = 0.3, AHEAD_MAX = 8.0;
	/** 一 tick 最多拆多少格（大片树冠分几 tick 拆完）。 */
	public static final int MAX_PER_TICK = 512;
	/** 世界外框最多扫多少格（再大 = 不扫：船形异常 / 位姿坏了时不在主线程上扫一大片）。 */
	public static final long VOLUME_MAX = 131072;

	private TrackFoliage() {
	}

	/** 推得平的软方块。 */
	public static boolean soft(TrackCrushBlock b) {
		return b != null && b.loaded() && !b.onShip() && !b.air() && !b.fluid() && !b.blockEntity() && b.solid() && !b.guarded() && !b.terrain()
				&& b.hardness() >= 0.0 && b.hardness() <= SOFT_MAX;
	}

	/** 运动方向往前扫多远 m（沿车头的车速 ≤ {@link TrackCrush#SPEED_MIN} = 不往前扫，只拆贴着的）。 */
	public static double ahead(double along) {
		return Math.abs(along) > TrackCrush.SPEED_MIN ? Math.min(AHEAD_MAX, AHEAD_BASE + AHEAD_SECONDS * Math.abs(along)) : 0.0;
	}

	/**
	 * 要拆的世界格：{@code extent} = 本船有碰撞箱的方块范围（船坞坐标 {minX, minY, minZ, maxX, maxY, maxZ}，含两端，{@link TrackHullShape#extent}），
	 * {@code fx / fz} = 车头轴（船坞坐标），{@code pose} = 当前位姿。车身盒（各边 {@link #MARGIN}）+ 沿运动方向往前 {@link #ahead} 的扫掠盒里的软方块，
	 * 至多 {@link #MAX_PER_TICK} 格。
	 */
	public static List<int[]> cells(TrackCrushWorld w, int[] extent, int fx, int fz, WheelBodyState pose) {
		List<int[]> out = new ArrayList<>();
		if (w == null || extent == null || extent.length < 6 || pose == null || Math.abs(fx) + Math.abs(fz) != 1) return out;
		// 船形里一格碰撞方块都没有（extent 还是 MAX / MIN 初值）→ 不扫
		if (extent[0] > extent[3] || extent[1] > extent[4] || extent[2] > extent[5]) return out;
		// 船坞坐标下的盒：[lo, hi]（方块范围 → 连续坐标 + 边距）
		double[] lo = {extent[0] - MARGIN, extent[1] - MARGIN, extent[2] - MARGIN}, hi = {extent[3] + 1 + MARGIN, extent[4] + 1 + MARGIN, extent[5] + 1 + MARGIN};
		WheelVec fwdShip = new WheelVec(fx, 0, fz);
		double along = pose.vel().dot(pose.rot().apply(fwdShip));
		double reach = ahead(along);
		if (reach > 0) {
			int axis = fx != 0 ? 0 : 2;
			int sign = (fx != 0 ? fx : fz) * (along > 0 ? 1 : -1);
			if (sign > 0) hi[axis] += reach;
			else lo[axis] -= reach;
		}
		// 世界外框（盒的 8 个角）
		double minX = Double.POSITIVE_INFINITY, minY = minX, minZ = minX, maxX = Double.NEGATIVE_INFINITY, maxY = maxX, maxZ = maxX;
		for (int c = 0; c < 8; c++) {
			WheelVec p = pose.toWorld(new WheelVec((c & 1) == 0 ? lo[0] : hi[0], (c & 2) == 0 ? lo[1] : hi[1], (c & 4) == 0 ? lo[2] : hi[2]));
			minX = Math.min(minX, p.x); maxX = Math.max(maxX, p.x);
			minY = Math.min(minY, p.y); maxY = Math.max(maxY, p.y);
			minZ = Math.min(minZ, p.z); maxZ = Math.max(maxZ, p.z);
		}
		if (!(Double.isFinite(minX) && Double.isFinite(maxX) && Double.isFinite(minY) && Double.isFinite(maxY) && Double.isFinite(minZ) && Double.isFinite(maxZ))) return out;
		long x0 = (long) Math.floor(minX), x1 = (long) Math.floor(maxX), y0 = (long) Math.floor(minY), y1 = (long) Math.floor(maxY);
		long z0 = (long) Math.floor(minZ), z1 = (long) Math.floor(maxZ);
		if ((x1 - x0 + 1) * (y1 - y0 + 1) * (z1 - z0 + 1) > VOLUME_MAX) return out;
		for (int y = (int) y0; y <= y1; y++) for (int x = (int) x0; x <= x1; x++) for (int z = (int) z0; z <= z1; z++) {
			if (!w.solid(x, y, z)) continue;
			// 格中心变回船坞坐标落在盒里（各边放宽半格：格只要碰到盒就算）
			WheelVec s = pose.toShip(new WheelVec(x + 0.5, y + 0.5, z + 0.5));
			if (s.x < lo[0] - 0.5 || s.x > hi[0] + 0.5 || s.y < lo[1] - 0.5 || s.y > hi[1] + 0.5 || s.z < lo[2] - 0.5 || s.z > hi[2] + 0.5) continue;
			if (!soft(w.block(x, y, z, 1))) continue;
			out.add(new int[]{x, y, z});
			if (out.size() >= MAX_PER_TICK) return out;
		}
		return out;
	}
}
