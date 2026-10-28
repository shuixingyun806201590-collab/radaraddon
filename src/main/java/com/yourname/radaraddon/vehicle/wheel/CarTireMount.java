package com.yourname.radaraddon.vehicle.wheel;

/**
 * CT-1 汽车轮胎的安装几何与驱动符号（纯 Java，顶层类）：方块实体与离线仿真 {@code tools/ai/test_car_tire_sim.py} 共用。
 * <p>
 * 方块是一格驱动单元，轮胎挂在外侧：挂点（= 物理轮心上方的减震上端）= 方块中心 + 上 × (anchorY − 0.5) + 外侧 × anchorSide，
 * anchorY 使静载轮心正在方块中心（与内侧面接进来的 Create 传动杆同高）。
 * <p>
 * Create 0.5.1：画面绕转轴<b>正方向</b>右手旋转、角度 ∝ 转速（{@code KineticBlockEntityRenderer.kineticRotationTransform}），
 * 所以正转速时贴地的轮子向 (轴正向 × 上) 滚动。同一根轴两端的左右轮胎转速相同 → 滚动方向相同。
 */
public final class CarTireMount {
	private CarTireMount() {}

	/** 挂点（船坞坐标）。{@code outboard} = 外侧单位向量（水平）。 */
	public static WheelVec anchor(int bx, int by, int bz, WheelVec outboard, WheelKind kind) {
		return new WheelVec(bx + 0.5, by + kind.anchorY, bz + 0.5).addScaled(outboard, kind.anchorSide);
	}

	/** Create 正转速时轮子沿车头方向滚动的符号（±1）：(轴正向 × 上) · 车头。 */
	public static double driveSign(WheelVec axisPositive, WheelVec forward) {
		return axisPositive.cross(WheelVec.UP).dot(forward) >= 0 ? 1.0 : -1.0;
	}

	/** 静载时轮心在挂点下方多少格（= 行程 × (1 − 下沉比例)）；设计上等于 anchorY − 0.5。 */
	public static double staticHubDrop(WheelKind kind) {
		return kind.travel * (1.0 - kind.sag);
	}
}
