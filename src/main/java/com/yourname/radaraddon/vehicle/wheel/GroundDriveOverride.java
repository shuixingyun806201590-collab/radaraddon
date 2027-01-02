package com.yourname.radaraddon.vehicle.wheel;

/**
 * GV-1 地面 AI 驱动覆盖（PL-007 L0）：AI 每 tick（主线程 20 Hz）给一艘船写一份，车轮方块实体构造 {@link WheelCommand} 时用它
 * 代替 Create 转速与红石量（{@link #command}）；物理线程不读它（不新增每子步工作）。顶层类，不可变，纯 Java。
 * <ul>
 *   <li>新鲜（写入后 ≤ {@link #FRESH_TICKS} tick）才用；过期 → 原有 Create / 红石逻辑逐字段不变；</li>
 *   <li>履带覆盖（{@link #drive}，{@code steer} = NaN）只操纵本模组的履带（TR-1…4）：按挂点在质心哪一侧（相对核心车头）取左 / 右目标地速，
 *       履带朝向与核心相反时取反；转向靠两侧速度差；标准车轮、汽车轮胎、起落架一律不覆盖（原逻辑）；</li>
 *   <li>GV-10 汽车覆盖（{@link #driveCar}，{@code steer} 有限）只操纵 CT-1 汽车轮胎：转向 = {@code steer}，目标地速按挂点在质心哪侧取左 / 右
 *       （电子差速：转弯时外侧快、内侧慢；不分就等于锁死差速器，外侧轮刹、内侧轮推，6 轮车满舵半径从 6.4 m 涨到 17 m）；
 *       轮胎朝向与核心相反时速度与转向都取反；哪几个轮子真的转、转多少（前 40% 轴距、阿克曼、随速度收舵）仍由求解器定；
 *       履带遇到汽车覆盖按两侧速度走；</li>
 *   <li>{@link #parking}：核心被拆（AI 放手）后的驻车——刹死、不驱动，一直到这艘船收到 Create 转速或红石（玩家接手）为止（履带与汽车轮胎）；</li>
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
 * @param steer   GV-10 汽车覆盖的转向 −1..1（右正，相对核心车头；NaN = 履带覆盖）
 * @param ai      CREW-P2：AI 写的（默认）→ 车轮命令带 {@link WheelCommand#AI_DRIVE}（不走 RB-1 反转刹车）；玩家经车组驾驶员开车写 false（{@link #manual()}），
 *                与玩家自己的车一样吃 RB-1（用户 11-14“AI 车不走 RB-1，玩家照旧”）
 */
public record GroundDriveOverride(double left, double right, double brake, WheelVec forward, WheelVec comShip, long tick,
		boolean parking, double steer, boolean ai, boolean truck) {
    public GroundDriveOverride(double left,double right,double brake,WheelVec forward,WheelVec comShip,long tick,
            boolean parking,double steer,boolean ai) {
        this(left,right,brake,forward,comShip,tick,parking,steer,ai,false);
    }

    /** Only the truck AI requests low gearing. No change to the blueprint or player settings. */
    public GroundDriveOverride truckDrive() {
        return new GroundDriveOverride(left,right,brake,forward,comShip,tick,parking,steer,ai,true);
    }
	/** 覆盖写入后几 tick 内算新鲜（AI 与车轮方块实体同一 tick 但先后不定，最多差一拍）。 */
	public static final int FRESH_TICKS = 2;
	/** 履带朝向与核心车头夹角余弦低于此值（横着装的）：不驱动，只跟 AI 刹车。 */
	public static final double ALIGN_MIN = 0.7;

	public GroundDriveOverride {
		brake = Double.isFinite(brake) ? WheelTuning.clamp01(brake) : 1.0;
		if (forward == null || !forward.finite() || forward.length() < 1e-6) forward = new WheelVec(0, 0, -1);
		forward = new WheelVec(forward.x, 0, forward.z).normalize(new WheelVec(0, 0, -1));
		if (comShip == null || !comShip.finite()) comShip = WheelVec.ZERO;
		if (Double.isFinite(steer)) steer = WheelTuning.clamp(steer, -1, 1);
	}

	public GroundDriveOverride(double left, double right, double brake, WheelVec forward, WheelVec comShip, long tick, boolean parking) {
		this(left, right, brake, forward, comShip, tick, parking, Double.NaN, true);
	}

	public GroundDriveOverride(double left, double right, double brake, WheelVec forward, WheelVec comShip, long tick, boolean parking,
			double steer) {
		this(left, right, brake, forward, comShip, tick, parking, steer, true);
	}

	/** CREW-P2：同一份覆盖，但算玩家驾驶（不带 {@link WheelCommand#AI_DRIVE}，吃 RB-1）。 */
	public GroundDriveOverride manual() {
		return new GroundDriveOverride(left, right, brake, forward, comShip, tick, parking, steer, false);
	}

	/** 本覆盖写车轮命令时带的标志位。 */
	int flags(int track) {
		return ai ? track | WheelCommand.AI_DRIVE : track;
	}

	/** AI 驾驶覆盖。 */
	public static GroundDriveOverride drive(double left, double right, double brake, WheelVec forward, WheelVec comShip, long tick) {
		return new GroundDriveOverride(left, right, brake, forward, comShip, tick, false);
	}

	/** GV-10 汽车（轮胎车）覆盖：左 / 右侧轮胎目标地速（沿核心车头；差 = 偏航角速度 × 轮距，电子差速）、转向 {@code steer}（−1..1 右正）。 */
	public static GroundDriveOverride driveCar(double left, double right, double steer, double brake, WheelVec forward, WheelVec comShip, long tick) {
		return new GroundDriveOverride(left, right, brake, forward, comShip, tick, false, Double.isFinite(steer) ? steer : 0.0);
	}

	/** 同上，两侧同速（直行 / 开环）。 */
	public static GroundDriveOverride driveCar(double speed, double steer, double brake, WheelVec forward, WheelVec comShip, long tick) {
		return driveCar(speed, speed, steer, brake, forward, comShip, tick);
	}

	/** 汽车覆盖（转向有限）：只操纵轮胎。 */
	public boolean car() {
		return Double.isFinite(steer);
	}

	/** 核心被拆：驻车（刹死），玩家接上 Create 转速 / 红石后让位。 */
	public static GroundDriveOverride park(WheelVec forward, long tick) {
		return new GroundDriveOverride(Double.NaN, Double.NaN, 1.0, forward, WheelVec.ZERO, tick, true);
	}

	/**
	 * CREW-P2（用户 11-17“接上我们 mod 的所有履带、轮胎”）：车组（玩家经驾驶员，{@link #ai} = false）的汽车覆盖也开标准车轮——前轮转向、目标地速，
	 * 同 CT-1 轮胎；AI 覆盖对标准车轮仍不生效（GV 台架 diffGear 不变）。起落架永远不吃。
	 */
	static boolean crewRoadWheel(GroundDriveOverride o, WheelKind kind) {
		return !o.ai && kind == WheelKind.STANDARD;
	}

	/** 这种轮子吃不吃覆盖：只有履带；车轮 / 轮胎 / 起落架不吃。 */
	public static boolean appliesTo(WheelKind kind) {
		return kind != null && kind.isTrack();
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
		if (o != null && kind != null && (kind.isTire() || crewRoadWheel(o, kind)) && (o.car() || o.parking) && anchorShip != null && forwardShip != null) {
			return tire(o, gameTime, kind, anchorShip, forwardShip, brake, steer, deployed, rpm, accel, extension, caster, track);
		}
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
		int ai = o.flags(track);   // GV-21: the AI's commands skip the RB-1 reverse brake (WheelCommand.AI_DRIVE); CREW-P2: crew driving does not
		if (Math.abs(align) < ALIGN_MIN) return new WheelCommand(o.brake, 0.0, deployed, Double.NaN, accel, extension, caster, ai);
		int side = o.sideOf(anchorShip);
		double v = side > 0 ? o.right : side < 0 ? o.left : 0.5 * (o.left + o.right);
		if (kind.isTrack() && Double.isFinite(o.left) && Double.isFinite(o.right)) {
			// Reserve the differential before limiting translation, including manual pivot turns.
			double top = 256 * kind.speedPerRpm;
			if (kind == WheelKind.TRACK_GIANT && o.ai && o.left * o.right < 0) top = TrackGearbox.gearTop(1, top);
			double delta = WheelTuning.clamp((o.right - o.left) * 0.5, -top, top);
			double room = top - Math.abs(delta);
			v = WheelTuning.clamp((o.right + o.left) * 0.5, -room, room) + side * delta;
		}
		return new WheelCommand(o.brake, 0.0, deployed, Double.isFinite(v) ? Math.signum(align) * v : Double.NaN, accel, extension, caster, ai);
	}

	/**
	 * GV-10 汽车轮胎：驻车同履带（玩家给输入让位，否则刹死）；过期 → 原逻辑；新鲜 → 目标地速按挂点侧别取左 / 右（正中取均值）、转向 = steer，
	 * 轮胎反装两者取反；横着装的（|cos| &lt; {@link #ALIGN_MIN}）不驱动不转向、只跟 AI 刹车。
	 */
	private static WheelCommand tire(GroundDriveOverride o, long gameTime, WheelKind kind, WheelVec anchorShip, WheelVec forwardShip, double brake,
			double steer, double deployed, double rpm, double accel, double extension, double caster, int track) {
		if (o.parking) {
			boolean input = Double.isFinite(WheelTuning.driveSpeed(kind, rpm)) || brake > 0 || steer != 0;
			if (input) return new WheelCommand(brake, steer, deployed, WheelTuning.driveSpeed(kind, rpm), accel, extension, caster, track);
			return new WheelCommand(1.0, 0.0, deployed, Double.NaN, accel, extension, caster, track);
		}
		if (!o.fresh(gameTime)) {
			return new WheelCommand(brake, steer, deployed, WheelTuning.driveSpeed(kind, rpm), accel, extension, caster, track);
		}
		double align = forwardShip.normalize(o.forward).dot(o.forward);
		int ai = o.flags(track);   // GV-21: no RB-1 reverse brake for the AI (WheelCommand.AI_DRIVE); CREW-P2: crew driving keeps it
		if (Math.abs(align) < ALIGN_MIN) return new WheelCommand(o.brake, 0.0, deployed, Double.NaN, accel, extension, caster, ai);
		int side = o.sideOf(anchorShip);
		double sgn = Math.signum(align), v = side > 0 ? o.right : side < 0 ? o.left : 0.5 * (o.left + o.right);
        if(o.ai && o.truck && kind.isTire() && o.brake==0 && Double.isFinite(v) && accel>0){
            double low=WheelTuning.clamp((4.0-Math.abs(v))/2.0,0.0,1.0);
            accel+=low*(WheelTuning.DRIVE_ACCEL_MAX-accel);
        }
		return new WheelCommand(o.brake, sgn * o.steer, deployed, Double.isFinite(v) ? sgn * v : Double.NaN, accel, extension, caster, ai);
	}
}
