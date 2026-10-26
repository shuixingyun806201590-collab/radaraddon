package com.yourname.radaraddon.vehicle.wheel;

/**
 * 起落架骨骼姿态（纯 Java，顶层类）：由"放下程度 / 舱门 / 减震压缩 / 转向 / 轮子滚转"算出每根骨骼的转角与位移。
 * 客户端渲染器（{@code client.LandingGearRenderer}）用它驱动 GeckoLib 骨骼；
 * {@code art/landing_gear/build.py} 与 3D 演示里有同式的 Python/JS 版本，{@code tools/ai/test_landing_gear_assets.py} 核对三者常量一致、
 * 且静载压缩时轮底正好落在物理接地点上。
 * <p>
 * 坐标（模型空间，像素，16 px = 1 格）：原点在方块底面中心，y 向上，车头 = −Z。铰点 T = (0, 8, 0) = 方块中心 = 物理挂点。
 * 角度约定与 GeckoLib 运行时一致：绕 +X 转正角会把向下的支柱甩向 −Z（前）；绕 +Y 转正角 = 向左。
 */
public final class LandingGearPose {
	public static final double PX = 16.0;
	public static final double TRUNNION_Y = 8.0;
	/** 作动筒在舱顶的铰点 (y, |z|)，在收起方向一侧；支柱上的接点在铰点下方 6 px。 */
	public static final double ACT_Y = 14.5, ACT_Z = 6.0, ACT_ATTACH = 6.0;
	public static final double DOOR_OPEN_DEG = 95.0;
	/** 扭力臂：上铰点在外筒下段（y = 2），下铰点在轮轴上方 1.5 px，两节等长。 */
	public static final double LINK_TOP_Y = 2.0, LINK_ABOVE_HUB = 1.5;

	public final double legRotX, pistonPosY, steerRotY, wheelRotX, doorAngle;
	public final double linkUpperRotX, linkLowerRotX, actuatorRotX, actuatorRodPosY;

	private LandingGearPose(double legRotX, double pistonPosY, double steerRotY, double wheelRotX, double doorAngle,
			double linkUpperRotX, double linkLowerRotX, double actuatorRotX, double actuatorRodPosY) {
		this.legRotX = legRotX;
		this.pistonPosY = pistonPosY;
		this.steerRotY = steerRotY;
		this.wheelRotX = wheelRotX;
		this.doorAngle = doorAngle;
		this.linkUpperRotX = linkUpperRotX;
		this.linkLowerRotX = linkLowerRotX;
		this.actuatorRotX = actuatorRotX;
		this.actuatorRodPosY = actuatorRodPosY;
	}

	/** 前轮向前收（+1），主轮向后收（−1），尾轮不收（0）。 */
	public static double foldSign(WheelKind kind) {
		return kind == WheelKind.NOSE_GEAR ? 1.0 : kind == WheelKind.MAIN_GEAR ? -1.0 : 0.0;
	}

	/** 扭力臂在支柱哪一侧（z 正负）：前轮在前、主轮在后。 */
	public static double linkSide(WheelKind kind) {
		return kind == WheelKind.NOSE_GEAR ? -1.0 : 1.0;
	}

	public static double linkLength(WheelKind kind) {
		return kind == WheelKind.NOSE_GEAR ? 7.3 : 6.5;
	}

	public static double ease(double t) {
		t = WheelTuning.clamp01(t);
		return t * t * (3 - 2 * t);
	}

	/**
	 * @param gear        0 收起 … 1 放下
	 * @param door        0 关 … 1 开
	 * @param compression 减震压缩 m
	 * @param steer       转向 rad（右正）
	 * @param spin        轮子滚转 rad（前滚为正）
	 */
	public static LandingGearPose of(WheelKind kind, double gear, double door, double compression, double steer, double spin) {
		double fold = foldSign(kind);
		double legRot = fold * (Math.PI / 2) * (1.0 - ease(gear));
		double comp = WheelTuning.clamp(Double.isFinite(compression) ? compression : 0.0, 0.0, kind.travel) * PX;
		double steerRot = kind.steerable ? -(Double.isFinite(steer) ? steer : 0.0) : 0.0;
		double wheelRot = -(Double.isFinite(spin) ? spin : 0.0);
		double doorAng = Math.toRadians(DOOR_OPEN_DEG) * ease(door);

		// 扭力臂：两铰点距离 d 随压缩变短，β = acos(d / 2L)
		double hubY = TRUNNION_Y - kind.travel * PX;
		double d0 = LINK_TOP_Y - (hubY + LINK_ABOVE_HUB);
		double len = linkLength(kind);
		double d = Math.max(0.5, d0 - comp);
		double beta = Math.acos(WheelTuning.clamp(d / (2 * len), -1, 1));
		double side = linkSide(kind);

		// 作动筒：舱顶铰点 → 支柱接点，转角与伸长
		double actRot = 0, rod = 0;
		if (fold != 0) {
			double ay = TRUNNION_Y - ACT_ATTACH * Math.cos(legRot), az = -ACT_ATTACH * Math.sin(legRot);
			double py = ACT_Y, pz = -fold * ACT_Z;
			double vy = ay - py, vz = az - pz;
			double l = Math.hypot(vy, vz), l0 = actuatorBaseLength(kind);
			actRot = Math.atan2(-vz, -vy);
			rod = -(l - l0);
		}
		return new LandingGearPose(legRot, comp, steerRot, wheelRot, doorAng, -side * beta, side * beta, actRot, rod);
	}

	/** 作动筒最短长度（收起时）= 外筒长度。 */
	public static double actuatorBaseLength(WheelKind kind) {
		double fold = foldSign(kind);
		if (fold == 0) return 0;
		double legRot = fold * Math.PI / 2;
		double ay = TRUNNION_Y - ACT_ATTACH * Math.cos(legRot), az = -ACT_ATTACH * Math.sin(legRot);
		return Math.hypot(ay - ACT_Y, az + fold * ACT_Z);
	}
}
