package com.yourname.radaraddon.vehicle.wheel;

/**
 * TR-6 G 物理线程记下的一次"履带格顶到墙"（{@link TrackCrushScan} → {@link TrackCrushQueue} → 主线程 {@link TrackCrushService}）。
 * 顶层 record，纯 Java，不可变（跨线程只传它）。
 *
 * @param x        墙那一格的世界方块坐标（{@link TrackCrush#cell}：接触点沿碾压方向往墙里挪 {@link TrackCrush#PROBE_DEPTH}）
 * @param y        同上
 * @param z        同上
 * @param point    接触点（世界系）
 * @param normal   接触法线（单位，指向车）
 * @param velocity 车上接触点的速度 m/s（世界系，相对世界地面）
 * @param vn       朝墙速度 −v·n m/s
 * @param mass     整车质量 kg
 * @param nanos    物理步时间（System.nanoTime）：主线程丢掉过期的（{@link TrackCrush#STALE_NANOS}）
 * @param giant    GT-1 R2 巨型履带（或带巨型履带的车体正面）记的：按 {@link TrackCrushTier#GIANT} 判
 * @param pushing  巨型履带正向接触面推进，允许低速清除易碎件
 */
public record TrackCrushCandidate(int x, int y, int z, WheelVec point, WheelVec normal, WheelVec velocity, double vn, double mass,
		long nanos, boolean giant, boolean pushing) {

	public TrackCrushCandidate(int x, int y, int z, WheelVec point, WheelVec normal, WheelVec velocity, double vn, double mass, long nanos, boolean giant) {
		this(x, y, z, point, normal, velocity, vn, mass, nanos, giant, false);
	}

	/** 普通履带（原构造，giant = false）。 */
	public TrackCrushCandidate(int x, int y, int z, WheelVec point, WheelVec normal, WheelVec velocity, double vn, double mass, long nanos) {
		this(x, y, z, point, normal, velocity, vn, mass, nanos, false);
	}

	/** 同一条候选标成巨型履带的。 */
	public TrackCrushCandidate asGiant() {
		return giant ? this : new TrackCrushCandidate(x, y, z, point, normal, velocity, vn, mass, nanos, true);
	}

	/** 去重键（{@link TrackCrush#key}，与 BlockPos.asLong 同一种打包）。 */
	public long key() { return TrackCrush.key(x, y, z); }
}
