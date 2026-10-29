package com.yourname.radaraddon.vehicle.wheel;

/**
 * 一只轮子在某个物理子步的接地结果（世界系）。顶层类。
 *
 * @param hit         是否接地
 * @param hubDistance 轮毂中心沿减振器从挂点伸出的距离（0 = 顶死，travel = 全伸）
 * @param normal      接地法线（单位，指向轮毂）
 * @param point       接地点
 * @param cap         TR-5 履带接地外形能压多深 m（{@link WheelGround#shoeCap} 里最大的，挡泥板处截住；圆轮 = +∞）：限位块按它起算
 * @param capGap      TR-5 压到底（外形各圆停在上限处）时离地的带符号间隙 m（负 = 顶死、压进地面这么深；圆轮 = +∞）：顶死时
 *                    hubDistance 按"地面低这么深"求（连续），求解器在 capPoint 处加硬接触（{@link WheelTuning#HARD_BETA}）
 * @param capPoint    TR-5 压到底时外形离地最近 / 压得最深的那一处（世界系）
 * @param capNormal   TR-5 那一处的地面法线（单位，指向车）
 */
public record WheelContact(boolean hit, double hubDistance, WheelVec normal, WheelVec point, double cap, double capGap, WheelVec capPoint,
		WheelVec capNormal) {
	public static final WheelContact MISS = new WheelContact(false, Double.NaN, WheelVec.UP, WheelVec.ZERO);

	public WheelContact(boolean hit, double hubDistance, WheelVec normal, WheelVec point) {
		this(hit, hubDistance, normal, point, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, WheelVec.ZERO, WheelVec.UP);
	}
}
