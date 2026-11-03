package com.yourname.radaraddon.ai.ground;

/**
 * GV-1 驾驶员一拍的输出：两侧履带目标地速 + 刹车（写成 {@code GroundDriveOverride}）与状态（给上层 / 调试指令）。顶层类，不可变。
 *
 * @param left     左侧履带目标地速 m/s（正 = 前进）
 * @param right    右侧
 * @param brake    0..1
 * @param status   {@link GroundDriver} 的状态码（IDLE / DRIVE / PIVOT / ARRIVED / ESCAPE / STUCK / NO_HEARTBEAT）
 * @param attempts 本目标已脱困次数
 * @param dist     到停车点的水平距离 m（没有停车点 = NaN）
 * @param stuckX   上报卡住的位置（STUCK 时有效，GV-2 标高代价格；否则 NaN）
 * @param stuckZ   同上
 * @param steer    GV-10 汽车（轮胎车）转向 −1..1（右正；履带车 = NaN，写成履带覆盖）
 */
public record GroundDriveOutput(double left, double right, double brake, int status, int attempts, double dist, double stuckX,
		double stuckZ, double steer) {
	public GroundDriveOutput(double left, double right, double brake, int status, int attempts, double dist, double stuckX, double stuckZ) {
		this(left, right, brake, status, attempts, dist, stuckX, stuckZ, Double.NaN);
	}

	/** 汽车输出（转向有限）：写汽车覆盖。 */
	public boolean car() {
		return Double.isFinite(steer);
	}
}
