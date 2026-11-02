package com.yourname.radaraddon.ai.ground;

import com.yourname.radaraddon.ai.ground.nav.GroundNavState;

/**
 * GV-INT 游戏侧接线（主线程，顶层类）：按 VS 船号在 GV-2 导航（{@code GroundNavPilot}，GV-4 / GV-5 持有）与 GV-1 驾驶员（{@link GroundPilots}）
 * 之间搬状态和意图，换算全部在 {@link GroundNavBridge}。每拍顺序：{@link #feed} → {@code pilot.tick(state, …)} → {@link #post}；导航换了路线 /
 * 卡住重规划后调 {@link #replanned}。
 */
public final class GroundNavLink {
	private GroundNavLink() {
	}

	/**
	 * 把这艘船驾驶员最近一拍看到的车体状态喂给导航状态。
	 *
	 * @return false = 这艘船还没有驾驶员状态（核心未报到 / 物理还没跑过一步），本拍不要 tick 导航
	 */
	public static boolean feed(long shipId, GroundNavState out) {
		GroundPilot p = GroundPilots.pilot(shipId);
		if (p == null || p.lastState() == null) return false;
		GroundNavBridge.toNav(p.lastState(), p.lastOutput(), out);
		return true;
	}

	/**
	 * 导航这一拍的意图换算后交给驾驶员（= 心跳；驾驶员脱困中照常投递，驾驶员自己忽略到脱困结束）。
	 *
	 * @param navArrived 导航已到达（{@code pilot.arrived()}）：终点交给驾驶员停车点模式停准
	 */
	public static void post(long shipId, com.yourname.radaraddon.ai.ground.nav.GroundDriveIntent in, GroundNavState own, boolean navArrived, long gameTime) {
		GroundPilots.post(shipId, GroundNavBridge.toDrive(in, own, navArrived), gameTime);
	}

	/**
	 * GV-4：车停在射击位上时让驾驶员原地转到 {@code navHeading}（正面装甲对威胁）；这一拍代替 {@link #post}（同样是心跳）。
	 */
	public static void face(long shipId, double navHeading, long gameTime) {
		GroundPilots.post(shipId, GroundNavBridge.face(navHeading), gameTime);
	}

	/** GV-11：倒车直退到 (x, z)，车头不转（正面朝敌）。 */
	public static void back(long shipId, double x, double z, double speed, long gameTime) {
		GroundPilots.post(shipId, GroundNavBridge.back(x, z, speed), gameTime);
	}

	/** 导航换路 / 卡住重规划：清驾驶员的卡住、脱困与到点状态（GV-1 卡的 {@code GroundPilots.reset}）。 */
	public static void replanned(long shipId) {
		GroundPilots.reset(shipId);
	}

	/** 驾驶员正在自己脱困（导航暂停无进展计时）。 */
	public static boolean driverBusy(long shipId) {
		GroundPilot p = GroundPilots.pilot(shipId);
		return p != null && GroundNavBridge.driverBusy(p.lastOutput());
	}
}
