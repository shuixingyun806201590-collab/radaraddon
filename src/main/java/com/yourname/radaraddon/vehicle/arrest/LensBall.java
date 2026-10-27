package com.yourname.radaraddon.vehicle.arrest;

/**
 * 菲涅尔透镜"肉丸"在第几格（AG-1，纯 Java，顶层类，客户端渲染器和离线仿真共用）。
 * <p>
 * 输入是钩尖相对透镜光心、在透镜坐标里的分量：{@code along} 沿透镜朝向（迎着来机，正 = 在透镜前方）、{@code up} 甲板法向、
 * {@code lateral} 横向。仰角 − 下滑角，每 {@link ArrestTuning#LENS_CELL_DEG} 一格，正中 = 第 {@code LENS_CELLS / 2} 格。
 * 偏低超出最下格仍亮最下面的红格（"红球"= 太低）；偏高超出最上格、在透镜后面或水平偏出 {@link #AZIMUTH_DEG} 外看不到光球，返回 −1。
 */
public final class LensBall {
	/** 透镜水平可视范围 ±（真实约 ±20°，给大一点让盘旋进近末段也能看到）。 */
	public static final double AZIMUTH_DEG = 25.0;

	private LensBall() {}

	public static int cell(double along, double up, double lateral, double glideDeg) {
		if (along <= 1e-6) return -1;
		if (Math.toDegrees(Math.atan2(Math.abs(lateral), along)) > AZIMUTH_DEG) return -1;
		double elev = Math.toDegrees(Math.atan2(up, Math.hypot(along, lateral)));
		int mid = ArrestTuning.LENS_CELLS / 2;
		int c = mid + (int) Math.round((elev - glideDeg) / ArrestTuning.LENS_CELL_DEG);
		if (c >= ArrestTuning.LENS_CELLS) return -1;
		return Math.max(0, c);
	}

	public static boolean red(int cell) {
		return cell >= 0 && cell < ArrestTuning.LENS_RED_CELLS;
	}
}
