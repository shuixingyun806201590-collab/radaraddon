package com.yourname.radaraddon.vehicle.wheel;

/**
 * TR-6 G R2 车体正面碾压的一份快照：船形（{@link TrackHullShape}）+ 主线程按当前位姿在运动方向那一面前方采的世界方块格（有碰撞箱 = 1）。
 * 顶层类，纯 Java，不可变：主线程 {@link TrackHullSampler} 每 tick 采一份交给 {@code VsWheelInducer}（volatile），物理线程
 * {@link TrackCrushScan#offerHull} 只读它（不读世界方块），同车轮地形条带的分工。
 */
public final class TrackHullFace {
	/** 一份最多采多少格（大车斜着开时外框大，超了就只采到装得下的前伸距离）。 */
	public static final int GRID_MAX = 8192;
	/** 往前采多远 m：车速 × 这么多秒 + {@link #REACH_BASE}，夹到 {@link #REACH_MAX}（盖住到下一次采样前车头扫过的距离 + 物理那边的提前量）。 */
	public static final double REACH_SECONDS = 0.15, REACH_BASE = 0.5, REACH_MAX = 4.0;

	public final TrackHullShape shape;
	/** 采的是车头面（true，前进）还是车尾面（倒车）。 */
	public final boolean front, pushing;
	public final int ox, oy, oz, nx, ny, nz;
	private final long[] bits;
	/** 采样时间（System.nanoTime）：物理线程不用过期的（{@link TrackCrush#STALE_NANOS}）。 */
	public final long nanos;

	private TrackHullFace(TrackHullShape shape, boolean front, int ox, int oy, int oz, int nx, int ny, int nz, long[] bits, long nanos, boolean pushing) {
		this.shape = shape;
		this.front = front;
		this.pushing = pushing;
		this.ox = ox;
		this.oy = oy;
		this.oz = oz;
		this.nx = nx;
		this.ny = ny;
		this.nz = nz;
		this.bits = bits;
		this.nanos = nanos;
	}

	/** 世界格 (x, y, z) 采到时有碰撞箱；采样范围外 = false（不知道就不当墙）。 */
	public boolean solid(int x, int y, int z) {
		int i = x - ox, j = y - oy, k = z - oz;
		if (i < 0 || j < 0 || k < 0 || i >= nx || j >= ny || k >= nz) return false;
		int idx = (i * ny + j) * nz + k;
		return (bits[idx >> 6] >>> (idx & 63) & 1L) != 0;
	}

	/**
	 * 主线程：车沿车头的速度够（|v| &gt; {@link TrackCrush#SPEED_MIN}）才采：运动方向那一面的采样点到它往前 reach 处的外框（各边多一格）
	 * 里每一格问一次 {@link TrackCrushWorld#solid}。太慢 / 船形没有 / 外框超 {@link #GRID_MAX} 且缩到一格也装不下 → null。
	 */
	public static TrackHullFace sample(TrackHullShape shape, WheelBodyState pose, TrackCrushWorld w, long nanos) {
		return sample(shape, pose, w, nanos, false, false);
	}

	static TrackHullFace sample(TrackHullShape shape, WheelBodyState pose, TrackCrushWorld w, long nanos, boolean giant, boolean pushing) {
		if (shape == null || pose == null || w == null) return null;
		WheelVec fwd = shape.heading(pose, true);
		double along = pose.vel().dot(fwd);
		if (!TrackCrush.moving(Math.abs(along), giant, pushing)) return null;
		boolean front = along > 0;
		double[] pts = shape.world(pose, front);
		if (pts.length < 3) return null;
		WheelVec dir = front ? fwd : fwd.mul(-1);
		double reach = Math.min(REACH_MAX, Math.abs(along) * REACH_SECONDS + REACH_BASE);
		while (true) {
			double minX = Double.POSITIVE_INFINITY, minY = minX, minZ = minX, maxX = Double.NEGATIVE_INFINITY, maxY = maxX, maxZ = maxX;
			for (int i = 0; i + 2 < pts.length; i += 3) {
				double x0 = pts[i], y0 = pts[i + 1], z0 = pts[i + 2], x1 = x0 + dir.x * reach, z1 = z0 + dir.z * reach;
				minX = Math.min(minX, Math.min(x0, x1));
				maxX = Math.max(maxX, Math.max(x0, x1));
				minZ = Math.min(minZ, Math.min(z0, z1));
				maxZ = Math.max(maxZ, Math.max(z0, z1));
				minY = Math.min(minY, y0);
				maxY = Math.max(maxY, y0);
			}
			int ox = (int) Math.floor(minX) - 1, oy = (int) Math.floor(minY) - 1, oz = (int) Math.floor(minZ) - 1;
			int nx = (int) Math.floor(maxX) + 2 - ox, ny = (int) Math.floor(maxY) + 2 - oy, nz = (int) Math.floor(maxZ) + 2 - oz;
			long cells = (long) nx * ny * nz;
			if (cells > GRID_MAX) {
				if (reach <= REACH_BASE) return null;
				reach = Math.max(REACH_BASE, reach / 2);
				continue;
			}
			long[] bits = new long[(int) ((cells + 63) >> 6)];
			for (int i = 0; i < nx; i++) for (int j = 0; j < ny; j++) for (int k = 0; k < nz; k++) {
				if (!w.solid(ox + i, oy + j, oz + k)) continue;
				int idx = (i * ny + j) * nz + k;
				bits[idx >> 6] |= 1L << (idx & 63);
			}
			return new TrackHullFace(shape, front, ox, oy, oz, nx, ny, nz, bits, nanos, pushing);
		}
	}
}
