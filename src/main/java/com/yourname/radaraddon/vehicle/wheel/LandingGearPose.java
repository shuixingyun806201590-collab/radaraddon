package com.yourname.radaraddon.vehicle.wheel;

/**
 * 起落架骨骼姿态（纯 Java，顶层类）：由"放下程度 / 舱门 / 减震压缩 / 转向 / 轮子滚转"算出每根骨骼的转角与位移。
 * 客户端渲染器（{@code client.LandingGearRenderer}）用它驱动 GeckoLib 骨骼；物理（{@link WheelVehicleSolver}）用
 * {@link #foldAngle}/{@link #shrinkMeters} 让收放途中的接地位置与画面一致。
 * {@code art/landing_gear/geometry.py} 与 3D 演示里有同式的 Python/JS 版本；{@code tools/ai/test_landing_gear_assets.py}
 * 核对三者常量一致，{@code art/landing_gear/animcheck.py} 逐帧查穿模 / 脱开 / 瞬移。
 * <p>
 * 坐标（模型空间，像素，16 px = 1 格）：原点在方块底面中心，y 向上，车头 = −Z。铰点 T = (0, 8, 0) = 方块中心 = 物理挂点。
 * 角度约定与 GeckoLib 运行时一致：绕 +X 转正角会把向下的支柱甩向 −Z（前）；绕 +Y 转正角 = 向左。
 */
public final class LandingGearPose {
	public static final double PX = 16.0;
	/** 整格起落架的铰点高度；半砖平收是 4（{@link #trunnionY}）。 */
	public static final double TRUNNION_Y = 8.0;
	/** 整格起落架：作动筒舱顶铰点 (ACT_Y, −fold×ACT_Z)，推拉耳轴上朝收起方向伸出的杠杆（长 LEVER px）。半砖见 FLAT_*。 */
	public static final double ACT_Y = 14.0, ACT_Z = 6.2, LEVER = 4.0;
	public static final double FLAT_ACT_Y = 6.25, FLAT_ACT_Z = 6.0, FLAT_LEVER = 2.25, FLAT_TWIST_DEG = 90.0;
	/** 扭力臂：上铰点在筒底环上方 LINK_ABOVE_RING px 的接耳，下铰点在轮轴高度。 */
	public static final double LINK_ABOVE_RING = 1.25, LINK_ABOVE_HUB = 0.0;
	/** 显示上减震最多压到行程的 50%（着陆峰值约 46%；再往上是限位块区）。 */
	public static final double MAX_VIS_COMP = 0.5;
	/** 收起时支柱缩短量 px（主轮/前轮），让机轮只占相邻一格。 */
	public static final double SHRINK_PX = 6.0;
	/** 串列双轮收起时缩 10.8 px（转向架与支柱平行、两轮躺在支柱旁进前一格）；侧边多轮收起 = 整套上升 POD_LIFT_PX。 */
	public static final double TANDEM_SHRINK_PX = 10.8, POD_LIFT_PX = 17.5;
	/** 串列双轮：缩短在折叠的前 60% 里做完（先缩后折，转向架不向前多甩出短舱）。 */
	public static final double TANDEM_SHRINK_LEAD = 0.6;
	/**
	 * EM-1 弹射杆（前起落架骨骼 {@code launch_bar}）：臂长 / 铰点在轮轴下多少 px / 铰点在轮轴前多少 px（取负 = 模型 −Z）/
	 * 臂端外伸挂头的半厚 / 放下后挂头最低棱离甲板 px。与 art/landing_gear/geometry.py 的 LB_LEN / LB_DROP / LB_ZC / LB_HEAD / LB_SEAT 一致。
	 */
	public static final double LAUNCH_BAR_LEN = 7.0, LAUNCH_BAR_DROP = 1.0, LAUNCH_BAR_ZC = -3.0;
	public static final double LAUNCH_BAR_HEAD = 0.6, LAUNCH_BAR_SEAT = 0.25;
	/** 机体与甲板平行时的放下转角（geometry.py LB_DEPLOY）。 */
	public static final double LAUNCH_BAR_DEPLOY = launchBarSeated(0.0);
	/**
	 * VW-2 大轮起落架（摇臂式）：摇臂长 px；减震器上铰点 (y, z)（模型 px，静载放下姿态，在支柱上）与下铰点离摇臂铰点多远 px。
	 * 静载时摇臂水平、轮轴正在挂点下方；摇臂铰点在轮轴前 ARM px。前轮双轮中间要让出弹射杆，用铰点处的扭簧筒、没有减震器。
	 * 与 art/landing_gear/geometry.py KINDS 同值（测试核对）。
	 */
	public static final double NOSE_BIG_ARM = 9.0, MAIN_BIG_ARM = 10.0, TAIL_BIG_ARM = 8.0;
	public static final double MAIN_BIG_SHOCK_Y = 1.0, MAIN_BIG_SHOCK_Z = 0.0, MAIN_BIG_SHOCK_ARM = 3.0;
	public static final double TAIL_BIG_SHOCK_Y = 0.5, TAIL_BIG_SHOCK_Z = 0.0, TAIL_BIG_SHOCK_ARM = 3.0;
	/** 大轮收起时摇臂上翻的收短量 px：收好后机轮在前一格，下半露在机腹外（半埋式），任意滚转角下轮顶 ≤ 方块顶。 */
	public static final double NOSE_BIG_SHRINK_PX = 8.3, MAIN_BIG_SHRINK_PX = 7.6;
	/** 大轮收放作动筒：杠杆从耳轴朝上伸 BIG_LEVER px，作动筒铰在舱顶后方 (BIG_ACT_Y, +BIG_ACT_Z)（机轮收进前方，后方空着）。 */
	public static final double BIG_LEVER = 5.0, BIG_ACT_Y = 14.0, BIG_ACT_Z = 5.5;

	public final double legRotX, twistRotY, extScaleY, lowerPosY, bogieRotX, pistonPosY, steerRotY, wheelRotX, doorAngle;
	public final double linkUpperRotX, linkLowerRotX, actuatorRotX, actuatorRodPosY;
	/** 摇臂式：摇臂转角（压缩上摆为负）、弹射杆吊架（反转摇臂角，保持水平）、减震器转角与伸缩。 */
	public final double armRotX, yokeRotX, shockRotX, shockRodPosY;

	private LandingGearPose(double legRotX, double twistRotY, double extScaleY, double lowerPosY, double bogieRotX, double pistonPosY,
			double steerRotY, double wheelRotX, double doorAngle, double linkUpperRotX, double linkLowerRotX,
			double actuatorRotX, double actuatorRodPosY, double armRotX, double shockRotX, double shockRodPosY) {
		this.legRotX = legRotX;
		this.twistRotY = twistRotY;
		this.extScaleY = extScaleY;
		this.lowerPosY = lowerPosY;
		this.bogieRotX = bogieRotX;
		this.pistonPosY = pistonPosY;
		this.steerRotY = steerRotY;
		this.wheelRotX = wheelRotX;
		this.doorAngle = doorAngle;
		this.linkUpperRotX = linkUpperRotX;
		this.linkLowerRotX = linkLowerRotX;
		this.actuatorRotX = actuatorRotX;
		this.actuatorRodPosY = actuatorRodPosY;
		this.armRotX = armRotX;
		this.yokeRotX = -armRotX;
		this.shockRotX = shockRotX;
		this.shockRodPosY = shockRodPosY;
	}

	/** 前轮 / 串列 / 两种大轮向前收（+1），主轮 / 半砖向后收（−1），尾轮不收（0）。 */
	public static double foldSign(WheelKind kind) {
		return kind == WheelKind.NOSE_GEAR || kind == WheelKind.TANDEM_GEAR || kind == WheelKind.NOSE_BIG || kind == WheelKind.MAIN_BIG ? 1.0
				: (kind == WheelKind.MAIN_GEAR || kind == WheelKind.FLAT_GEAR) ? -1.0 : 0.0;
	}

	/** VW-2 摇臂长 px（0 = 不是摇臂式）。 */
	public static double armLength(WheelKind kind) {
		return kind == WheelKind.NOSE_BIG ? NOSE_BIG_ARM : kind == WheelKind.MAIN_BIG ? MAIN_BIG_ARM
				: kind == WheelKind.TAIL_BIG ? TAIL_BIG_ARM : 0.0;
	}

	public static boolean trailingArm(WheelKind kind) {
		return armLength(kind) > 0;
	}

	/** 摇臂式里带油气减震器的（主、尾）；前轮是扭簧。 */
	public static boolean hasShock(WheelKind kind) {
		return kind == WheelKind.MAIN_BIG || kind == WheelKind.TAIL_BIG;
	}

	/** 大轮（摇臂式）收放作动筒用朝上的杠杆、铰点在舱顶后方。 */
	static boolean leverUp(WheelKind kind) {
		return kind == WheelKind.NOSE_BIG || kind == WheelKind.MAIN_BIG;
	}

	/** 铰点高度 px（= 物理挂点）。 */
	public static double trunnionY(WheelKind kind) {
		return kind.anchorY * PX;
	}

	static double actY(WheelKind kind) { return kind == WheelKind.FLAT_GEAR ? FLAT_ACT_Y : leverUp(kind) ? BIG_ACT_Y : ACT_Y; }

	static double actZ(WheelKind kind) { return kind == WheelKind.FLAT_GEAR ? FLAT_ACT_Z : leverUp(kind) ? BIG_ACT_Z : ACT_Z; }

	static double lever(WheelKind kind) { return kind == WheelKind.FLAT_GEAR ? FLAT_LEVER : leverUp(kind) ? BIG_LEVER : LEVER; }

	/** 作动筒舱顶铰点的 z（模型 px）：普通的在收起方向一侧（−fold × ACT_Z），大轮在后方（+BIG_ACT_Z）。 */
	static double actMountZ(WheelKind kind) { return leverUp(kind) ? BIG_ACT_Z : -foldSign(kind) * actZ(kind); }

	/** 扭力臂在支柱哪一侧（z 正负）：前轮在前、主轮在后。 */
	public static double linkSide(WheelKind kind) {
		return kind == WheelKind.NOSE_GEAR ? -1.0 : 1.0;
	}

	public static double linkLength(WheelKind kind) {
		return kind == WheelKind.NOSE_GEAR || kind == WheelKind.TANDEM_GEAR ? 7.5 : kind == WheelKind.MAIN_GEAR ? 7.0 : 5.0;  // 尾轮/串列/侧边无扭力臂；半砖 5.0
	}

	/** 外筒下端 y（px）：保证最大显示压缩时轮轴座碰不到筒底环。 */
	public static double cylinderBottom(WheelKind kind) {
		return kind == WheelKind.NOSE_GEAR ? 0.6 : kind == WheelKind.MAIN_GEAR ? 0.8 : kind == WheelKind.FLAT_GEAR ? -1.5
				: kind == WheelKind.TANDEM_GEAR ? -0.1 : kind == WheelKind.POD_GEAR ? -8.0 : 5.5;
	}

	/** 舱门：主轮向下外翻 95°（+1）；前轮向上内翻 90° 贴侧墙（−1，转向的前轮会扫到下翻的门）。 */
	public static double doorSigned(WheelKind kind) {
		return kind == WheelKind.NOSE_GEAR || kind == WheelKind.NOSE_BIG ? -Math.toRadians(90.0)
				: (kind == WheelKind.MAIN_GEAR || kind == WheelKind.FLAT_GEAR || kind == WheelKind.TANDEM_GEAR
						|| kind == WheelKind.POD_GEAR || kind == WheelKind.MAIN_BIG) ? Math.toRadians(95.0) : 0.0;
	}

	/** 弹射杆骨骼绕 X 转角 rad（bar 0 收起朝上 .. 1 放下挂梭车；机体与甲板平行）。 */
	public static double launchBarRotX(double bar) {
		return launchBarRotX(bar, 0.0);
	}

	/** 同上，放下角按机体相对甲板的低头角 rad 修正（挂头一直坐在梭车前、甲板上方 {@link #LAUNCH_BAR_SEAT}）。 */
	public static double launchBarRotX(double bar, double pitchDown) {
		return launchBarRotX(WheelKind.NOSE_GEAR, bar, pitchDown);
	}

	/** 同上，按这种前起落架的轮半径与弹射杆铰点算（大轮前起落架铰点离甲板与标准前轮同高）。 */
	public static double launchBarRotX(WheelKind kind, double bar, double pitchDown) {
		return -launchBarSeated(kind, pitchDown) * ease(bar);
	}

	/** 弹射杆铰点在轮轴下多少 px：标准前轮 {@link #LAUNCH_BAR_DROP}；大轮前起落架再低 (r − 标准前轮 r)，离甲板同高。 */
	public static double launchBarDrop(WheelKind kind) {
		return LAUNCH_BAR_DROP + kind.launchBarHubDrop() * PX;
	}

	/**
	 * 真实弹射杆是铰在前起落架上的，挂头由梭车托着：机体相对甲板俯仰时杆子自己转。前轮压在甲板上 → 轮轴离甲板恒为轮半径；
	 * 铰点 (轮轴前 −ZC, 轮轴下 DROP) 随机体转 pitchDown（低头为正，rad）；求挂头最低棱（杆端下沿）正好在甲板上方 SEAT 的
	 * 放下角（相对机体）。geometry.py {@code lb_seated} 同式。
	 */
	public static double launchBarSeated(double pitchDown) {
		return launchBarSeated(WheelKind.NOSE_GEAR, pitchDown);
	}

	public static double launchBarSeated(WheelKind kind, double pitchDown) {
		double r = kind.radius * PX, fwd = -LAUNCH_BAR_ZC, drop = launchBarDrop(kind);
		double pivotH = r - drop * Math.cos(pitchDown) - fwd * Math.sin(pitchDown);
		double c = (LAUNCH_BAR_SEAT - pivotH) / Math.hypot(LAUNCH_BAR_LEN, LAUNCH_BAR_HEAD);
		return Math.acos(Math.max(-1.0, Math.min(1.0, c))) - Math.atan2(LAUNCH_BAR_HEAD, LAUNCH_BAR_LEN) - pitchDown;
	}

	/** 放下坐稳时挂头中心在轮轴前多少 m（沿甲板量；梭车画面按它锁到挂头后面）。 */
	public static double launchBarTipAhead(double pitchDown) {
		return launchBarTipAhead(WheelKind.NOSE_GEAR, pitchDown);
	}

	/** 同上，按这种前起落架算；相对的是它报给弹射器的（虚拟）挂点（轮轴下移 {@link WheelKind#launchBarHubDrop}）。 */
	public static double launchBarTipAhead(WheelKind kind, double pitchDown) {
		double fwd = -LAUNCH_BAR_ZC, a = LAUNCH_BAR_LEN - 0.3;  // 挂头沿杆占末端 0.6 px，取中心
		double drop = launchBarDrop(kind) - kind.launchBarHubDrop() * PX;  // 从虚拟挂点量（= 标准前轮的 DROP）
		double phiDeck = launchBarSeated(kind, pitchDown) + pitchDown;
		return (fwd * Math.cos(pitchDown) - drop * Math.sin(pitchDown) + a * Math.sin(phiDeck)) / PX;
	}

	public static double ease(double t) {
		t = WheelTuning.clamp01(t);
		return t * t * (3 - 2 * t);
	}

	/** 支柱折叠角 rad（0 = 放下竖直）。 */
	public static double foldAngle(WheelKind kind, double gear) {
		return foldSign(kind) * (Math.PI / 2) * (1.0 - ease(gear));
	}

	/** 收起时的缩短量 px（满收）：前/主 6、串列 2、侧边多轮 = 整套上升量、大轮 = 摇臂上翻量；半砖平收靠转平，不缩短。 */
	public static double shrinkPx(WheelKind kind) {
		if (kind == WheelKind.NOSE_GEAR || kind == WheelKind.MAIN_GEAR) return SHRINK_PX;
		if (kind == WheelKind.TANDEM_GEAR) return TANDEM_SHRINK_PX;
		if (kind == WheelKind.POD_GEAR) return POD_LIFT_PX;
		if (kind == WheelKind.NOSE_BIG) return NOSE_BIG_SHRINK_PX;
		if (kind == WheelKind.MAIN_BIG) return MAIN_BIG_SHRINK_PX;
		return 0.0;
	}

	/** 侧边多轮：收起与减震压缩都让整套沿导轨上升（lower 骨骼），没有可见活塞。 */
	public static boolean lifts(WheelKind kind) {
		return kind == WheelKind.POD_GEAR;
	}

	/** 收放途中支柱缩短量（m）；物理按它缩短接地行程（侧边多轮即上升量）。 */
	public static double shrinkMeters(WheelKind kind, double gear) {
		if (!kind.retractable) return 0.0;
		double lead = kind == WheelKind.TANDEM_GEAR ? TANDEM_SHRINK_LEAD : 1.0;
		return shrinkPx(kind) * Math.min(1.0, (1.0 - ease(gear)) / lead) / PX;
	}

	/** 半砖平收：下半支柱绕自身轴转的角度 rad（放下 0 → 收起 90°）。 */
	public static double twistAngle(WheelKind kind, double gear) {
		return kind == WheelKind.FLAT_GEAR ? Math.toRadians(FLAT_TWIST_DEG) * (1.0 - ease(gear)) : 0.0;
	}

	/** 没放到底时前轮回中（回中凸轮），放下最后 10% 才放开转向。 */
	public static double steerFactor(double gear) {
		return ease((gear - 0.9) / 0.1);
	}

	/**
	 * @param gear        0 收起 … 1 放下
	 * @param door        0 关 … 1 开
	 * @param compression 减震压缩 m
	 * @param steer       转向 rad（右正）
	 * @param spin        轮子滚转 rad（前滚为正）
	 */
	/** 能加长支柱的起落架（前/主/半砖平收；收起前先缩回 0，见 {@link StrutExtender}）；尾轮固定。 */
	public static boolean extendable(WheelKind kind) {
		return kind == WheelKind.NOSE_GEAR || kind == WheelKind.MAIN_GEAR || kind == WheelKind.FLAT_GEAR
				|| kind == WheelKind.TANDEM_GEAR || kind == WheelKind.NOSE_BIG || kind == WheelKind.MAIN_BIG;
	}

	public static LandingGearPose of(WheelKind kind, double gear, double door, double compression, double steer, double spin) {
		return of(kind, gear, door, compression, steer, spin, 0.0);
	}

	/** @param extension 支柱加长（格 = m，0..3）：撑杆管按格数沿 Y 缩放，下面整套油气柱下移 16 px/格。 */
	public static LandingGearPose of(WheelKind kind, double gear, double door, double compression, double steer, double spin,
			double extension) {
		double ext = extendable(kind) && Double.isFinite(extension) ? WheelTuning.clamp(extension, 0.0, WheelTuning.STRUT_EXT_MAX) : 0.0;
		double fold = foldSign(kind);
		double legRot = foldAngle(kind, gear);
		double maxPx = MAX_VIS_COMP * kind.travel * PX;
		double comp = WheelTuning.clamp(Double.isFinite(compression) ? compression * PX : 0.0, 0.0, maxPx);
		boolean lift = lifts(kind);
		double piston = lift ? 0.0 : Math.min(comp + shrinkMeters(kind, gear) * PX, maxPx);
		double lower = -ext * PX + (lift ? shrinkMeters(kind, gear) * PX + comp : 0.0);
		double steerRot = kind.steerable && kind.isGear() ? -(Double.isFinite(steer) ? steer : 0.0) * steerFactor(gear) : 0.0;
		double wheelRot = -(Double.isFinite(spin) ? spin : 0.0);  // 摇臂式在下面再反转摇臂角
		double doorAng = doorSigned(kind) * ease(door);

		// 扭力臂：两铰点距离 d 随活塞上移变短，β = acos(d / 2L)
		double hubY = trunnionY(kind) - kind.travel * PX;
		double d0 = cylinderBottom(kind) + LINK_ABOVE_RING - (hubY + LINK_ABOVE_HUB);
		double len = linkLength(kind);
		double d = Math.max(0.5, d0 - piston);
		double beta = Math.acos(WheelTuning.clamp(d / (2 * len), -1, 1));
		double side = linkSide(kind);

		// 作动筒：舱顶铰点 → 杠杆端，转角与伸长
		double actRot = 0, rod = 0;
		if (fold != 0) {
			double[] tip = leverTip(kind, legRot);
			double vy = tip[0] - actY(kind), vz = tip[1] - actMountZ(kind);
			actRot = Math.atan2(-vz, -vy);
			rod = -(Math.hypot(vy, vz) - actuatorRange(kind)[0]);
		}
		double bogie = kind == WheelKind.TANDEM_GEAR ? -legRot : 0.0;  // 转向架反转：收放全程保持水平
		// VW-2 摇臂式：活塞位移换成摇臂转角（轮轴竖直位置与物理一致），减震器跟着转、伸缩；没有活塞 / 扭力臂
		double arm = 0, shock = 0, shockRod = 0, linkU = -side * beta, linkL = side * beta;
		if (trailingArm(kind)) {
			arm = armAngle(kind, piston);
			if (hasShock(kind)) {
				double[] v = shockVector(kind, arm);
				shock = Math.atan2(-v[1], -v[0]);
				shockRod = -(Math.hypot(v[0], v[1]) - shockRange(kind)[0]);
			}
			piston = 0;
			linkU = 0;
			linkL = 0;
			wheelRot -= arm;  // 机轮挂在摇臂上：反转摇臂角，只按滚转转
		}
		return new LandingGearPose(legRot, twistAngle(kind, gear), Math.max(1e-4, ext), lower, bogie, piston, steerRot, wheelRot,
				doorAng, linkU, linkL, actRot, rod, arm, shock, shockRod);
	}

	/**
	 * 摇臂转角 rad（骨骼绕 X，正 = 轮轴端向下）：静载时摇臂水平；有效压缩 px（含收起时的收短量）让轮轴竖直上移同样多：
	 * sin θ = (静载压缩 − 压缩) / 摇臂长。
	 */
	public static double armAngle(WheelKind kind, double compressionPx) {
		double la = armLength(kind);
		if (la <= 0) return 0.0;
		double sagPx = kind.sag * kind.travel * PX;
		return Math.asin(WheelTuning.clamp((sagPx - compressionPx) / la, -1.0, 1.0));
	}

	/** 减震器上铰点 (y, z)、下铰点离摇臂铰点距离 px。 */
	static double[] shockMount(WheelKind kind) {
		return kind == WheelKind.MAIN_BIG ? new double[]{MAIN_BIG_SHOCK_Y, MAIN_BIG_SHOCK_Z, MAIN_BIG_SHOCK_ARM}
				: new double[]{TAIL_BIG_SHOCK_Y, TAIL_BIG_SHOCK_Z, TAIL_BIG_SHOCK_ARM};
	}

	/** 减震器上铰点 → 下铰点（随摇臂转角 θ）的向量 (y, z)；摇臂铰点 = 静载轮轴前 ARM px。 */
	static double[] shockVector(WheelKind kind, double armRot) {
		double la = armLength(kind), ys = trunnionY(kind) - kind.travel * PX * (1.0 - kind.sag);
		double[] m = shockMount(kind);
		double ay = ys - m[2] * Math.sin(armRot), az = -la + m[2] * Math.cos(armRot);
		return new double[]{ay - m[0], az - m[1]};
	}

	/** 杠杆端（模型空间 y, z），随支柱转角绕 X 转：普通的朝收起方向伸出，大轮朝上伸出。 */
	static double[] leverTip(WheelKind kind, double legRot) {
		double ly = leverUp(kind) ? lever(kind) : 0.0, lz = leverUp(kind) ? 0.0 : -foldSign(kind) * lever(kind);
		return new double[]{trunnionY(kind) + ly * Math.cos(legRot) - lz * Math.sin(legRot), ly * Math.sin(legRot) + lz * Math.cos(legRot)};
	}

	private static final double[] NOSE_RANGE = computeRange(WheelKind.NOSE_GEAR);
	private static final double[] MAIN_RANGE = computeRange(WheelKind.MAIN_GEAR);
	private static final double[] FLAT_RANGE = computeRange(WheelKind.FLAT_GEAR);
	private static final double[] TANDEM_RANGE = computeRange(WheelKind.TANDEM_GEAR);
	private static final double[] NOSE_BIG_RANGE = computeRange(WheelKind.NOSE_BIG);
	private static final double[] MAIN_BIG_RANGE = computeRange(WheelKind.MAIN_BIG);
	private static final double[] MAIN_BIG_SHOCK = computeShockRange(WheelKind.MAIN_BIG);
	private static final double[] TAIL_BIG_SHOCK = computeShockRange(WheelKind.TAIL_BIG);

	/** 作动筒在整个收放行程里的最短/最长长度（采样 900 份，与 geometry.py 同式；类加载时算好）。 */
	public static double[] actuatorRange(WheelKind kind) {
		return kind == WheelKind.NOSE_GEAR ? NOSE_RANGE.clone() : kind == WheelKind.MAIN_GEAR ? MAIN_RANGE.clone()
				: kind == WheelKind.FLAT_GEAR ? FLAT_RANGE.clone() : kind == WheelKind.TANDEM_GEAR ? TANDEM_RANGE.clone()
				: kind == WheelKind.NOSE_BIG ? NOSE_BIG_RANGE.clone() : kind == WheelKind.MAIN_BIG ? MAIN_BIG_RANGE.clone()
				: new double[]{0, 0};
	}

	/** 摇臂式减震器在 0..最大显示压缩里的最短/最长长度（采样 900 份，与 geometry.py 同式）。 */
	public static double[] shockRange(WheelKind kind) {
		return kind == WheelKind.MAIN_BIG ? MAIN_BIG_SHOCK.clone() : kind == WheelKind.TAIL_BIG ? TAIL_BIG_SHOCK.clone()
				: new double[]{0, 0};
	}

	private static double[] computeRange(WheelKind kind) {
		double fold = foldSign(kind);
		if (fold == 0) return new double[]{0, 0};
		double lo = Double.POSITIVE_INFINITY, hi = 0;
		for (int n = 0; n <= 900; n++) {
			double[] tip = leverTip(kind, fold * (Math.PI / 2) * n / 900.0);
			double l = Math.hypot(tip[0] - actY(kind), tip[1] - actMountZ(kind));
			lo = Math.min(lo, l);
			hi = Math.max(hi, l);
		}
		return new double[]{lo, hi};
	}

	private static double[] computeShockRange(WheelKind kind) {
		if (!hasShock(kind)) return new double[]{0, 0};
		double maxPx = MAX_VIS_COMP * kind.travel * PX, lo = Double.POSITIVE_INFINITY, hi = 0;
		for (int n = 0; n <= 900; n++) {
			double[] v = shockVector(kind, armAngle(kind, maxPx * n / 900.0));
			double l = Math.hypot(v[0], v[1]);
			lo = Math.min(lo, l);
			hi = Math.max(hi, l);
		}
		return new double[]{lo, hi};
	}
}
