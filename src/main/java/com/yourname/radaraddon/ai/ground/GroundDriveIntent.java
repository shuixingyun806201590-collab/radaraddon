package com.yourname.radaraddon.ai.ground;

/**
 * GV-2 → GV-1 驱动意图（PL-007 第 6 段接口约定）：L2 局部规划 / 战术层每拍给一份，{@link GroundDriver} 负责执行与保护。
 * 顶层类，不可变，纯 Java。航向约定见 {@link GroundState}。
 * <p>
 * 优先级：有停车点 → 开到停车点停准（速度取绝对值为巡航上限，负 = 倒车开过去）；否则有航向 → 保持航向；否则有曲率 → 按曲率转；
 * 都没有 → 按当前航向直行（速度 0 = 刹停）。
 *
 * @param speed     期望速度 m/s（可负 = 倒车；NaN 当 0）
 * @param heading   期望航向 rad（NaN = 不指定）
 * @param curvature 期望曲率 1/m（右转为正；NaN = 不指定；偏航率 = 曲率 × max(|实际速度|, 1 m/s)，倒车不反号——GV-2 局部层的定义，
 *                  换算见 {@link GroundNavBridge}）
 * @param stopX     停车点世界 x（NaN = 没有）
 * @param stopZ     停车点世界 z
 */
public record GroundDriveIntent(double speed, double heading, double curvature, double stopX, double stopZ) {
	public static final GroundDriveIntent STOP = new GroundDriveIntent(0.0, Double.NaN, Double.NaN, Double.NaN, Double.NaN);

	public GroundDriveIntent {
		if (!Double.isFinite(speed)) speed = 0.0;
		if (!Double.isFinite(heading)) heading = Double.NaN;
		if (!Double.isFinite(curvature)) curvature = Double.NaN;
		if (!Double.isFinite(stopX) || !Double.isFinite(stopZ)) {
			stopX = Double.NaN;
			stopZ = Double.NaN;
		}
	}

	/** 开到 (x, z) 停住；speed 为巡航上限，负 = 倒车过去。 */
	public static GroundDriveIntent toPoint(double x, double z, double speed) {
		return new GroundDriveIntent(speed, Double.NaN, Double.NaN, x, z);
	}

	public static GroundDriveIntent heading(double heading, double speed) {
		return new GroundDriveIntent(speed, heading, Double.NaN, Double.NaN, Double.NaN);
	}

	public static GroundDriveIntent curvature(double curvature, double speed) {
		return new GroundDriveIntent(speed, Double.NaN, curvature, Double.NaN, Double.NaN);
	}

	public boolean hasStop() {
		return !Double.isNaN(stopX);
	}

	public boolean hasHeading() {
		return !Double.isNaN(heading);
	}

	public boolean hasCurvature() {
		return !Double.isNaN(curvature);
	}
}
