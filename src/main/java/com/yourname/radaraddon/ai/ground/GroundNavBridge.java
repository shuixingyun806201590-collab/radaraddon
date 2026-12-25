package com.yourname.radaraddon.ai.ground;

import com.yourname.radaraddon.ai.ground.nav.GroundNavMath;
import com.yourname.radaraddon.ai.ground.nav.GroundNavState;

/**
 * GV-INT 适配层（纯 Java，顶层类，无状态）：GV-2 导航与 GV-1 驾驶员之间的约定换算，两边各自的约定都不改。
 * <ul>
 *   <li>航向：GV-2 {@code h = atan2(dx, dz)}（0 = 南 +Z，前 = (sin h, cos h)，+X 东 = +π/2）；GV-1 {@code yaw = atan2(fx, −fz)}
 *       （0 = 北 −Z，+X 东 = +π/2，右转为正）。两者 {@code yaw = π − h}（东都是 +π/2，南 / 北互换），偏航角速度与曲率反号：GV-2 的"航向增大"
 *       = 面朝南时转向东 = 左转 = GV-1 的负偏航。</li>
 *   <li>意图：STOP → 刹停；PIVOT → GV-1 航向意图、速度 0（驾驶员按原地转向执行，误差 &lt; 45° 时用差速零均值转）；DRIVE → GV-1 曲率意图
 *       （偏航率 = 曲率 × max(|实际速度|, 1 m/s)，两边同一定义），离路线终点 ≤ {@link #FINAL_APPROACH} m 且前进时换成 GV-1 停车点意图，
 *       让驾驶员自己规划刹车、停在 0.5 m 内并报 ARRIVED；导航在 2.5 m 到达半径内报 ARRIVED（意图变 STOP）后，终点仍交给驾驶员停车点模式
 *       （{@code navArrived}），不然导航一到 2.5 m 就刹，停在 1.3–2 m 外（闭环台实测）。</li>
 *   <li>回喂：{@link GroundState}（质心、航向、沿车头速度、偏航角速度）→ {@link GroundNavState}；{@code driverStuck} = 驾驶员自己三次脱困
 *       失败后上报的 STUCK（GV-1 卡住判据比 GV-2 的"指令 ≥ 0.5 实际 &lt; 0.1 持续 3 s"更早触发并自己脱困，交给导航的是脱困失败）。
 *       驾驶员脱困中（ESCAPE）导航应暂停无进展计时（{@link #driverBusy}）。</li>
 * </ul>
 * 游戏侧按船号读写驾驶员见 {@link GroundNavLink}；离线闭环见 {@code tools/ai/ground/GroundChainBench.java}。
 */
public final class GroundNavBridge {
	/** 离路线终点这么近（m）就把 DRIVE 换成 GV-1 停车点意图（GV-2 的 finalApproach 同为 10 m）。 */
	public static final double FINAL_APPROACH = 10.0;
	/** 导航已到达后驾驶员停准最后 ≤ 2.5 m 的巡航上限 m/s。 */
	public static final double ARRIVE_SPEED = 2.0;
	/**
	 * GV-7：导航已到达后停车点离车超过这么远（m，到达半径 2.5 + 0.5）就不交给驾驶员、原地刹停。停准只对到达半径内的最后一小段成立；
	 * "arrived partial"（PARTIAL 路线终点重规划后不能更近）带的是上一条路线的终点（4 车台实测 4.4 m 外）。
	 */
	public static final double ARRIVE_SETTLE_MAX = 3.0;

	private GroundNavBridge() {
	}

	/** GV-2 航向 → GV-1 航向。 */
	public static double navHeadingToYaw(double h) {
		return GroundState.wrap(Math.PI - h);
	}

	/** GV-1 航向 → GV-2 航向（同一式：π − x 是对合）。 */
	public static double yawToNavHeading(double yaw) {
		return GroundNavMath.wrap(Math.PI - yaw);
	}

	/** GV-2 曲率 / 偏航角速度（航向增大为正）→ GV-1（右转为正）：反号。 */
	public static double navTurnToDrive(double navCurvatureOrRate) {
		return -navCurvatureOrRate;
	}

	public static double driveTurnToNav(double driveCurvatureOrRate) {
		return -driveCurvatureOrRate;
	}

	/**
	 * GV-2 这一拍的意图 → GV-1 意图。
	 *
	 * @param in  导航意图（每拍改写的同一个对象）
	 * @param own 导航侧的本车状态（停车点换算用它的位置算剩余距离；null 时只按 stopDistance）
	 */
	public static GroundDriveIntent toDrive(com.yourname.radaraddon.ai.ground.nav.GroundDriveIntent in, GroundNavState own) {
		return toDrive(in, own, false);
	}

	/**
	 * 同上；{@code navArrived} = 导航已到达（{@code GroundNavPilot.arrived()}）：它的 STOP 带着路线终点，换成驾驶员的停车点意图以 {@link #ARRIVE_SPEED}
	 * 停准；没有终点坐标时刹停。
	 */
	public static GroundDriveIntent toDrive(com.yourname.radaraddon.ai.ground.nav.GroundDriveIntent in, GroundNavState own, boolean navArrived) {
		if (in == null) return GroundDriveIntent.STOP;
		if (navArrived && in.mode == com.yourname.radaraddon.ai.ground.nav.GroundDriveIntent.STOP && Double.isFinite(in.stopX) && Double.isFinite(in.stopZ)) {
			// GV-7 驾驶员停车点模式直开 / 原地转向对准停车点，不过 GV-2 局部避撞：停车点附近有车（in.stopClear 假）或停车点已远就原地刹停
			// GV-10：汽车（in.settle 有限）导航在转弯半径的 1.5 倍内就算到，剩下的交给驾驶员停车点模式（倒出转弯圆再开过去）
			double settle = Double.isFinite(in.settle) ? in.settle : ARRIVE_SETTLE_MAX;
			if (!in.stopClear || own != null && Math.hypot(in.stopX - own.x, in.stopZ - own.z) > settle) return GroundDriveIntent.STOP;
			return GroundDriveIntent.toPoint(in.stopX, in.stopZ, ARRIVE_SPEED);
		}
		if (in.mode == com.yourname.radaraddon.ai.ground.nav.GroundDriveIntent.PIVOT) {
			return GroundDriveIntent.heading(navHeadingToYaw(in.heading), 0.0);
		}
		if (in.mode != com.yourname.radaraddon.ai.ground.nav.GroundDriveIntent.DRIVE) return GroundDriveIntent.STOP;
		boolean hasStop = Double.isFinite(in.stopX) && Double.isFinite(in.stopZ);
		if (hasStop && in.speed > 0.0) {
			double left = in.stopDistance;
			if (own != null) left = Math.min(left, Math.hypot(in.stopX - own.x, in.stopZ - own.z));
			// GV-7 停车点附近有车：仍下发局部层校核过的曲率意图（驾驶员的停车点模式不避车）
			if (left <= FINAL_APPROACH && in.stopClear) return GroundDriveIntent.toPoint(in.stopX, in.stopZ, in.speed);
		}
		return GroundDriveIntent.curvature(navTurnToDrive(in.curvature), in.speed);
	}

	/**
	 * GV-4：战术层的"原地转向面对威胁"→ GV-1 航向意图、速度 0（车停在射击位上把正面装甲对准目标；导航那一拍的意图不下发）。
	 */
	public static GroundDriveIntent face(double navHeading) {
		return GroundDriveIntent.heading(navHeadingToYaw(navHeading), 0.0);
	}

	/** GV-11：战术层的"倒车直退到 (x, z)"→ GV-1 停车点意图、负速度（驾驶员倒车开过去，车头不掉）。 */
	public static GroundDriveIntent back(double x, double z, double speed) {
		return GroundDriveIntent.toPoint(x, z, -Math.abs(speed));
	}

	/** GV-4：战术层限速（巡逻 / 行军 / 受损）：前进的 DRIVE 意图速度夹到 cap（NaN = 不限）；原地改写同一个意图对象。 */
	public static com.yourname.radaraddon.ai.ground.nav.GroundDriveIntent cap(com.yourname.radaraddon.ai.ground.nav.GroundDriveIntent in, double cap) {
		if (in != null && !Double.isNaN(cap) && in.mode == com.yourname.radaraddon.ai.ground.nav.GroundDriveIntent.DRIVE && in.speed > cap) in.speed = cap;
		return in;
	}

	/**
	 * GV-1 车体状态 + 驾驶员最近一拍输出 → GV-2 本车状态（每拍调；{@code out} 复用）。
	 *
	 * @param s   驾驶员看到的车体状态（{@link GroundPilot#lastState()}）
	 * @param o   驾驶员最近一拍输出（{@link GroundPilot#lastOutput()}；null = 还没跑过）
	 * @param out 导航状态
	 */
	public static void toNav(GroundState s, GroundDriveOutput o, GroundNavState out) {
		out.set(s.x(), s.z(), s.y(), yawToNavHeading(s.yaw()), s.speed(), driveTurnToNav(s.yawRate()));
		out.driverStuck = o != null && o.status() == GroundDriver.STUCK;
		out.waitingForTraffic = o != null && o.status() == GroundDriver.TRAFFIC;
	}

	/** 驾驶员正在自己脱困（导航这几秒不要把"无进展"算成卡住，也不要换意图）。 */
	public static boolean driverBusy(GroundDriveOutput o) {
		return o != null && o.status() == GroundDriver.ESCAPE;
	}
}
