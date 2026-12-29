package com.yourname.radaraddon.vehicle.wheel;

/**
 * 一只轮子本 tick 的控制量（主线程算好，物理线程只读）。顶层类，不可变。
 * <p>
 * 红石与 HUD 按船汇总，起落架可由 TaxiControl 接管 Create 目标地速。
 *
 * @param brake      0..1 刹车（只对可刹的轮子生效）
 * @param steer      −1..1 转向指令（右正；只对可转向的轮子生效）
 * @param deployed   0..1 起落架放下程度（1 = 放下锁定；&lt;0.02 视为收起，无地面力）
 * @param driveSpeed 目标地速 m/s（沿车头，正 = 前进）；NaN = 没接动力 / 停转 / 过载 → 自由滚动
 * @param driveAccel 玩家设定的加速度 m/s²（只在有 driveSpeed 时用）
 * @param extension  支柱加长 m（0..{@link WheelTuning#EXTENSION_MAX}；起落架加长 0..{@link WheelTuning#STRUT_EXT_MAX}、液压限速伸缩；TU-1 汽车胎 / 履带下移）：轮子整体再往下伸这么多
 * @param caster     EM-1 R4：前轮挂在弹射器上时自由随动（真机放下弹射杆即断开前轮转向）：轮子没有侧向力、转角 = 这个值 rad
 *                   （右正，= 机头相对轨道偏航取反，轮子和弹射杆顺着轨道）；NaN = 正常转向
 * @param track      TR-4 履带损伤标志（{@link TrackDamage#flags}）：{@link #TRACK_NO_DRIVE} 不驱动不刹车、{@link #TRACK_BARE} 履带甩掉
 *                   光负重轮滚（滚阻大）、{@link #TRACK_LOST} 本格负重轮没了（不接地）；其他轮子 0。
 *                   TR-6 F：{@link #TRACK_BOGIE_FRONT} / {@link #TRACK_BOGIE_REAR} 本格是平衡肘一组里车头 / 车尾那格（同组另一格在车尾 /
 *                   车头方向正好一格，求解器按挂点配对，{@link TrackBogie#mates}）；负重轮没了的格不配对。
 *                   WD-1：{@link #WHEEL_FLAT} 非履带车轮爆胎；车轮被打飞 = {@link #TRACK_LOST}
 */
public record WheelCommand(double brake, double steer, double deployed, double driveSpeed, double driveAccel,
		double extension, double caster, int track) {
	public static final WheelCommand FREE = new WheelCommand(0, 0, 1, Double.NaN, 0, 0);
	public static final int TRACK_NO_DRIVE = 1, TRACK_BARE = 2, TRACK_LOST = 4, TRACK_BOGIE_FRONT = 8, TRACK_BOGIE_REAR = 16;
	/**
	 * CH-1 克里斯蒂悬挂：这一排履带断了 / 甩掉，负重轮直接驱动（不置 {@link #TRACK_NO_DRIVE} / {@link #TRACK_BARE}）：驱动 / 刹车 / 抓地按胶胎
	 * × {@link WheelTuning#CHRISTIE_WHEEL_GRIP}，不驱动时滚阻按胶胎（{@link WheelTuning#ROLLING}）。
	 */
	public static final int TRACK_ON_WHEELS = 32;
	/**
	 * WD-1 车轮爆胎（{@link WheelDamage#flags}，只给非履带轮子）：按瘪了的半径接地（{@link WheelSpec#radius}）、抓地变小、另加拖拽
	 * （{@link WheelVehicleSolver}，{@link WheelTuning#FLAT_RADIUS} 等）。轮子被打飞走现成的 {@link #TRACK_LOST}（不接地）。
	 */
	public static final int WHEEL_FLAT = 32;
	/**
	 * GV-21 地面 AI 驾驶覆盖写的命令（{@link GroundDriveOverride#command}，履带与汽车轮胎）：不走 RB-1 反转刹车
	 * （{@link WheelVehicleSolver}）。AI 用两侧反向的目标地速做原地 / 低速转向和倒车修正，刹车走自己的 {@link #brake}；
	 * 按刹车处理后地面 AI 台架 10 项变红（排行军车体相撞、遮挡时开火、搜残骸 60 s），关掉 RB-1 即恢复（用户 11-14 选：AI 车不走 RB-1，玩家照旧）。
	 */
	public static final int AI_DRIVE = 64;
	// Local physics snapshot only. No network bitfield or change to saved flags.
	public static final int GIANT_WORN = 128, GIANT_COLLAPSED = 256;
	/** 起落架方向键已在主线程按速率平滑，求解器只做随速收舵和转向几何。仅物理快照。 */
	public static final int TAXI_STEER = 512;

	public double giantGrip() {
		if (noDrive() || bare()) return 1.0;
		return (track & GIANT_WORN) != 0 ? 2.5 : 5.0;
	}

	public WheelCommand(double brake, double steer, double deployed, double driveSpeed, double driveAccel) {
		this(brake, steer, deployed, driveSpeed, driveAccel, 0.0);
	}

	public WheelCommand(double brake, double steer, double deployed, double driveSpeed, double driveAccel, double extension) {
		this(brake, steer, deployed, driveSpeed, driveAccel, extension, Double.NaN);
	}

	public WheelCommand(double brake, double steer, double deployed, double driveSpeed, double driveAccel, double extension, double caster) {
		this(brake, steer, deployed, driveSpeed, driveAccel, extension, caster, 0);
	}

	public WheelCommand {
		extension = Double.isFinite(extension) ? WheelTuning.clamp(extension, 0.0, WheelTuning.EXTENSION_MAX) : 0.0;
		brake = Double.isFinite(brake) ? WheelTuning.clamp01(brake) : 0.0;
		steer = Double.isFinite(steer) ? WheelTuning.clamp(steer, -1, 1) : 0.0;
		deployed = Double.isFinite(deployed) ? WheelTuning.clamp01(deployed) : 1.0;
		driveAccel = Double.isFinite(driveAccel) ? WheelTuning.clamp(driveAccel, 0, WheelTuning.DRIVE_ACCEL_MAX) : 0.0;
		if (!Double.isFinite(driveSpeed) || driveAccel <= 0) driveSpeed = Double.NaN;
		caster = Double.isFinite(caster) ? WheelTuning.clamp(caster, -Math.PI / 2, Math.PI / 2) : Double.NaN;
		// TR-4 履带断 / 甩掉 / 主动轮坏：主动轮不再拖着履带，这一排不驱动也刹不住；负重轮没了：本格不接地（同收起）
		if ((track & TRACK_NO_DRIVE) != 0) {
			driveSpeed = Double.NaN;
			brake = 0.0;
		}
		if ((track & TRACK_LOST) != 0) deployed = 0.0;
		// TR-6 F 负重轮没了的格不进平衡肘（同组那格回独立：求解器配不到对）
		if ((track & TRACK_LOST) != 0) track &= ~(TRACK_BOGIE_FRONT | TRACK_BOGIE_REAR);
	}

	/** TR-4 履带甩掉、光负重轮在地上滚。 */
	public boolean bare() { return (track & TRACK_BARE) != 0; }

	/** TR-5 R1 这一排履带断了 / 主动轮坏了、不驱动（还挂在轮子上被车拖着走）。 */
	public boolean noDrive() { return (track & TRACK_NO_DRIVE) != 0; }

	/** CH-1 克里斯蒂悬挂履带断了 / 甩掉：负重轮直接驱动（{@link #TRACK_ON_WHEELS}）。 */
	public boolean onWheels() { return (track & TRACK_ON_WHEELS) != 0; }

	public boolean driving() { return !Double.isNaN(driveSpeed); }

	/** 自由随动（挂在弹射器上的前轮）：没有侧向力，转角 = {@link #caster}。 */
	public boolean castering() { return !Double.isNaN(caster); }

	public boolean stowed() { return deployed < WheelTuning.STOWED_BELOW; }

	/** WD-1 这只车轮爆胎了（{@link #WHEEL_FLAT}）。 */
	public boolean flat() { return (track & WHEEL_FLAT) != 0; }
}
