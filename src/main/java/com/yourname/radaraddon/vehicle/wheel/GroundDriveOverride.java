package com.yourname.radaraddon.vehicle.wheel;

/**
 * GV-1 地面 AI 驱动覆盖（PL-007 L0）：AI 每 tick（主线程 20 Hz）给一艘船写一份，车轮方块实体构造 {@link WheelCommand} 时用它
 * 代替 Create 转速与红石量（{@link #command}）；物理线程不读它（不新增每子步工作）。顶层类，不可变，纯 Java。
 * <ul>
 *   <li>新鲜（写入后 ≤ {@link #FRESH_TICKS} tick）才用；过期 → 原有 Create / 红石逻辑逐字段不变；</li>
 *   <li>履带：按挂点在质心哪一侧（相对核心车头）取左 / 右目标地速，履带朝向与核心相反时取反；转向仍靠两侧速度差；</li>
 *   <li>标准车轮 / 汽车轮胎：两侧平均速度 + 速度差折成转向（只认与核心同向的轮子）；起落架类不覆盖；</li>
 *   <li>{@link #parking}：核心被拆（AI 放手）后的驻车——刹死、不驱动，一直到这艘船收到 Create 转速或红石（玩家接手）为止；</li>
 *   <li>TR-4 履带损伤标志照常交给 {@link WheelCommand}（断 / 甩掉 / 主动轮坏那一排不驱动不刹）；自动档仍由 {@link TrackGearbox} 定。</li>
 * </ul>
 *
 * @param left    左侧履带目标地速 m/s（沿核心车头，正 = 前进；NaN = 不驱动）
 * @param right   右侧
 * @param brake   0..1 刹车
 * @param forward 核心车头（船体系单位向量，水平）
 * @param comShip 写入时的质心（船坞坐标）：分左右侧用
 * @param tick    写入时的 gameTime
 * @param parking 核心被拆后的驻车（不看新鲜度，玩家给输入就让位）
 */
public record GroundDriveOverride(double left, double right, double brake, WheelVec forward, WheelVec comShip, long tick,
		boolean parking) {
	/** 覆盖写入后几 tick 内算新鲜（AI 与车轮方块实体同一 tick 但先后不定，最多差一拍）。 */
	public static final int FRESH_TICKS = 2;
	/** 车轮转向：两侧速度差（m/s）÷ max(1, |平均速度|) × 此增益 = 转向指令。 */
	public static final double WHEEL_STEER_GAIN = 2.0;
	/** 轮子朝向与核心车头夹角余弦低于此值（横着装的）：不驱动，只跟 AI 刹车。 */
	public static final double ALIGN_MIN = 0.7;

	public GroundDriveOverride {
		brake = Double.isFinite(brake) ? WheelTuning.clamp01(brake) : 1.0;
		if (forward == null || !forward.finite() || forward.length() < 1e-6) forward = new WheelVec(0, 0, -1);
		forward = new WheelVec(forward.x, 0, forward.z).normalize(new WheelVec(0, 0, -1));
		if (comShip == null || !comShip.finite()) comShip = WheelVec.ZERO;
	}

	/** AI 驾驶覆盖。 */
	public static GroundDriveOverride drive(double left, double right, double brake, WheelVec forward, WheelVec comShip, long tick) {
		return new GroundDriveOverride(left, right, brake, forward, comShip, tick, false);
	}

	/** 核心被拆：驻车（刹死），玩家接上 Create 转速 / 红石后让位。 */
	public static GroundDriveOverride park(WheelVec forward, long tick) {
		return new GroundDriveOverride(Double.NaN, Double.NaN, 1.0, forward, WheelVec.ZERO, tick, true);
	}

	/** 这种轮子吃不吃覆盖：履带、标准车轮、汽车轮胎；起落架类不吃。 */
	public static boolean appliesTo(WheelKind kind) {
		return kind != null && (kind.isTrack() || kind.frontSteer());
	}

	/** 写入后到 {@code gameTime} 还新鲜（0..{@link #FRESH_TICKS} tick；时间倒退也算过期）。 */
	public boolean fresh(long gameTime) {
		long age = gameTime - tick;
		return age >= 0 && age <= FRESH_TICKS;
	}

	/** 核心车头的右方（船体系）：forward × UP（与求解器同式）。 */
	public WheelVec rightShip() {
		return forward.cross(WheelVec.UP).normalize(new WheelVec(1, 0, 0));
	}

	/** 挂点在质心哪侧：+1 右、−1 左、0 正中（两侧平均）。 */
	public int sideOf(WheelVec anchorShip) {
		double lat = anchorShip.sub(comShip).dot(rightShip());
		return lat > 0.05 ? 1 : lat < -0.05 ? -1 : 0;
	}

	/**
	 * 车轮方块实体构造本 tick 的 {@link WheelCommand}。没有覆盖 / 过期 / 这种轮子不吃覆盖 → 与原式
	 * {@code new WheelCommand(brake, steer, deployed, WheelTuning.driveSpeed(kind, rpm), accel, extension, caster, track)} 逐字段相同。
	 *
	 * @param rpm   原 Create 转速 × 驱动符号（过载 = 0）
	 * @param brake 原红石刹车 0..1
	 * @param steer 原红石转向
	 */
	public static WheelCommand command(GroundDriveOverride o, long gameTime, WheelKind kind, WheelVec anchorShip, WheelVec forwardShip,
			double brake, double steer, double deployed, double rpm, double accel, double extension, double caster, int track) {
		if (o == null || !appliesTo(kind) || anchorShip == null || forwardShip == null) {
			return new WheelCommand(brake, steer, deployed, WheelTuning.driveSpeed(kind, rpm), accel, extension, caster, track);
		}
		if (o.parking) {
			// 玩家接手（有转速 / 红石）→ 原逻辑；否则刹死
			boolean input = Double.isFinite(WheelTuning.driveSpeed(kind, rpm)) || brake > 0 || steer != 0;
			if (input) return new WheelCommand(brake, steer, deployed, WheelTuning.driveSpeed(kind, rpm), accel, extension, caster, track);
			return new WheelCommand(1.0, 0.0, deployed, Double.NaN, accel, extension, caster, track);
		}
		if (!o.fresh(gameTime)) {
			return new WheelCommand(brake, steer, deployed, WheelTuning.driveSpeed(kind, rpm), accel, extension, caster, track);
		}
		double align = forwardShip.normalize(o.forward).dot(o.forward);
		if (Math.abs(align) < ALIGN_MIN) return new WheelCommand(o.brake, 0.0, deployed, Double.NaN, accel, extension, caster, track);
		double sign = Math.signum(align);
		if (kind.isTrack()) {
			int side = o.sideOf(anchorShip);
			double v = side > 0 ? o.right : side < 0 ? o.left : 0.5 * (o.left + o.right);
			return new WheelCommand(o.brake, 0.0, deployed, Double.isFinite(v) ? sign * v : Double.NaN, accel, extension, caster, track);
		}
		// 车轮 / 轮胎：只认与核心同向的（反装的前后轴、左右都对调，按需再做）
		if (sign < 0) return new WheelCommand(o.brake, 0.0, deployed, Double.NaN, accel, extension, caster, track);
		double mean = 0.5 * (o.left + o.right);
		double st = Double.isFinite(mean) ? WheelTuning.clamp(WHEEL_STEER_GAIN * 0.5 * (o.left - o.right) / Math.max(1.0, Math.abs(mean)), -1, 1)
				: 0.0;
		return new WheelCommand(o.brake, st, deployed, Double.isFinite(mean) ? mean : Double.NaN, accel, extension, caster, track);
	}
}
