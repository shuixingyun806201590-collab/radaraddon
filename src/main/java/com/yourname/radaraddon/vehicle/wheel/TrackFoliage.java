package com.yourname.radaraddon.vehicle.wheel;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * GT-1 R3 巨型履带推平软方块（用户 11-16「你找 mc 里面的地形 包括树木 你模拟一下能不能运行」；顶层类、纯 Java：主线程
 * {@link TrackHullSampler} 每 tick 照着拆，离线仿真 test_track_giant_terrain 同一份）。
 * <p>
 * 离线拿原版 1.20.1 真生成的森林 / 针叶林 / 草甸 / 丘陵开 728 t 的巨型履带车：原木照碾压规则碾得动，树叶把车卡死——树冠连成一片，沿车头
 * 远超碾压的最厚层数，整段不拆；车停了车体正面就不采（要 &gt; {@link TrackCrush#SPEED_MIN}），贴着树叶起步永远推不动；甲板顶从下面
 * 顶进树冠没有正面可碾；车轮把低处的树叶当地面爬上去、翻车。树叶是实心方块，游戏里同样如此。
 * <p>
 * 软方块（{@link #soft}：硬度 ≤ {@link #SOFT_MAX}、不是天然地形、没有方块实体、不是流体、不在保护区 / 别的船上 = 树叶、巨型蘑菇块、
 * 地毯、雪层……）只要落在车身（各边 {@link #MARGIN}）或运动方向前方 {@link #ahead} 的盒里就拆，不看速度 / 厚度（推土机）。
 * 只给装着巨型履带的车（普通履带不变）。
 * <p>
 * GT-1 R4 树干（用户 11-16「把还没解决的问题解决了」：两履带间甲板高的原木顶住、碾压后车被弹飞、翻车）：离线逐帧查到车擦着树干开过去时，
 * 树干落在履带外缘内侧 0.1–0.3 m（车轮剖面两侧采样线 ±1.9 m 就在外缘内 0.1 m），剖面里凭空冒出一根 4–6 m 高的柱子、压进履带外形
 * 0.7–1.8 m，硬接触一步推出 33–44 MN（森林往后 −9 m/s、草甸往前 5 → 11 m/s、森林 1 号车道车头顶起来翻车）；树干只蹭到车身边上
 * 车体正面采样点（每列格中心）也看不到它，碾压从来不判。树（{@link #trunk}：{@code #minecraft:logs} + 天然蜂巢、硬度 ≤ {@link TrackCrush#HARDNESS_MAX}、
 * 不受保护）只要碰到车身盒（各边 {@link #MARGIN}，不含往前扫的那段）就推倒整棵：这一格连同上下连续的树干（各至多
 * {@link TrackCrush#FELL_MAX} 格）一起拆，不看速度、不扣车速（几百吨的车推一棵树）。往前扫的那段只拆软方块（树干照碾压规则，
 * 不提前几米凭空消失）。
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

	/** GT-1 R4 推得倒的树（树干 / 天然蜂巢，{@link TrackCrushBlock#tree}；蜂巢带方块实体也算，别的方块实体不算）：碰到车身就推倒。 */
	public static boolean trunk(TrackCrushBlock b) {
		return b != null && b.tree() && b.loaded() && !b.onShip() && !b.air() && !b.fluid() && b.solid() && !b.guarded()
				&& b.hardness() >= 0.0 && b.hardness() <= TrackCrush.HARDNESS_MAX;
	}

	/** 运动方向往前扫多远 m（沿车头的车速 ≤ {@link TrackCrush#SPEED_MIN} = 不往前扫，只拆贴着的）。 */
	public static double ahead(double along) {
		return Math.abs(along) > TrackCrush.SPEED_MIN ? Math.min(AHEAD_MAX, AHEAD_BASE + AHEAD_SECONDS * Math.abs(along)) : 0.0;
	}

	/**
	 * 要拆的世界格：{@code extent} = 本船有碰撞箱的方块范围（船坞坐标 {minX, minY, minZ, maxX, maxY, maxZ}，含两端，{@link TrackHullShape#extent}），
	 * {@code fx / fz} = 车头轴（船坞坐标），{@code pose} = 当前位姿。车身盒（各边 {@link #MARGIN}）+ 沿运动方向往前 {@link #ahead} 的扫掠盒里的软方块，
	 * 加上车身盒里的树干（连同上下连续的树干），至多 {@link #MAX_PER_TICK} 格。
	 */
	public static List<int[]> cells(TrackCrushWorld w, int[] extent, int fx, int fz, WheelBodyState pose) {
		List<int[]> out = new ArrayList<>();
		if (w == null || extent == null || extent.length < 6 || pose == null || Math.abs(fx) + Math.abs(fz) != 1) return out;
		// 船形里一格碰撞方块都没有（extent 还是 MAX / MIN 初值）→ 不扫
		if (extent[0] > extent[3] || extent[1] > extent[4] || extent[2] > extent[5]) return out;
		// 船坞坐标下的盒：车身 [body0, body1]（方块范围 → 连续坐标 + 边距）、扫掠 [lo, hi] = 车身 + 运动方向往前
		double[] body0 = {extent[0] - MARGIN, extent[1] - MARGIN, extent[2] - MARGIN}, body1 = {extent[3] + 1 + MARGIN, extent[4] + 1 + MARGIN, extent[5] + 1 + MARGIN};
		double[] lo = body0.clone(), hi = body1.clone();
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
		Set<Long> taken = new HashSet<>();
		for (int y = (int) y0; y <= y1; y++) for (int x = (int) x0; x <= x1; x++) for (int z = (int) z0; z <= z1; z++) {
			if (!w.solid(x, y, z) || taken.contains(TrackCrush.key(x, y, z))) continue;
			// 格中心变回船坞坐标落在盒里（各边放宽半格：格只要碰到盒就算）
			WheelVec s = pose.toShip(new WheelVec(x + 0.5, y + 0.5, z + 0.5));
			if (!inside(s, lo, hi)) continue;
			TrackCrushBlock b = w.block(x, y, z, 1);
			if (soft(b)) {
				taken.add(TrackCrush.key(x, y, z));
				out.add(new int[]{x, y, z});
			} else if (inside(s, body0, body1) && trunk(b)) {
				taken.add(TrackCrush.key(x, y, z));
				out.add(new int[]{x, y, z});
				// 整棵推倒：上下连续的树干（同 TrackCrushPlan.fell 的上限）
				for (int dir = 1; dir >= -1 && out.size() < MAX_PER_TICK; dir -= 2) {
					for (int k = 1; k <= TrackCrush.FELL_MAX && out.size() < MAX_PER_TICK; k++) {
						int yy = y + dir * k;
						long key = TrackCrush.key(x, yy, z);
						if (taken.contains(key) || !w.solid(x, yy, z) || !trunk(w.block(x, yy, z, 1))) break;
						taken.add(key);
						out.add(new int[]{x, yy, z});
					}
				}
			}
			if (out.size() >= MAX_PER_TICK) return out;
		}
		return out;
	}

	/** 船坞坐标点 s 落在盒 [lo, hi] 各边放宽半格里。 */
	private static boolean inside(WheelVec s, double[] lo, double[] hi) {
		return s.x >= lo[0] - 0.5 && s.x <= hi[0] + 0.5 && s.y >= lo[1] - 0.5 && s.y <= hi[1] + 0.5 && s.z >= lo[2] - 0.5 && s.z <= hi[2] + 0.5;
	}
}
