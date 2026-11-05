package com.yourname.radaraddon.ai.tac;

/**
 * 队友机（PL-014 R6）的盘旋中心——三套规划器（GaPlanner / TacPlanner / HeliPlanner）都绕 {@code memory.anchor} 巡逻，
 * 队友机只改这一个输入：平时 = 召唤点；呼叫中且该机型要飞过去（制空、直升机）= 呼叫点；油尽返航 = 远处的离场点。
 * 纯逻辑，无 Minecraft 类型（模拟台与生产代码共用）。顶层类。
 */
public final class SupportOrbit {
	/** 返航时离场点离召唤点的水平距离（m），飞到 {@link #GONE_DIST} 外就删船。 */
	public static final double EGRESS_DIST = 4000, GONE_DIST = 2500;
	/** 返航最长时间（s），到点仍未飞远也删（直升机慢）。 */
	public static final double GONE_TIME = 60;

	private SupportOrbit() {
	}

	/** 本 tick 的巡逻中心。 */
	public static TacV centre(TacV home, boolean rtb, TacV egress, boolean striking, boolean moveToCall, TacV strikePoint) {
		if (rtb && egress != null) return egress;
		if (striking && moveToCall && strikePoint != null) return strikePoint;
		return home;
	}

	/** 离场点：从召唤点经过本机当前位置继续往外 {@link #EGRESS_DIST}（就在召唤点上时朝 +Z）。 */
	public static TacV egress(TacV home, TacV pos) {
		TacV out = pos.sub(home).flat();
		TacV dir = out.len() > 1 ? out.unit() : new TacV(0, 0, 1);
		return new TacV(home.x + dir.x * EGRESS_DIST, home.y, home.z + dir.z * EGRESS_DIST);
	}

	/** 返航完成：离召唤点够远，或返航够久。 */
	public static boolean gone(TacV home, TacV pos, double rtbSeconds) {
		return pos.sub(home).flat().len() >= GONE_DIST || rtbSeconds >= GONE_TIME;
	}

	// ------------------------------------------------------------------ 指定进入方向（RW-3，用户 11-05：12 点钟盘选方向入场攻击）

	/**
	 * 就位圆半径（离目标，m）。RW-3b（用户 11-05："它飞的超级远，GPS 上都看不到，过了很久才飞回来进入攻击位置"）：原 2.5 / 3 km 加上
	 * 规划器绕就位点盘旋（半径 700），喷气机飞到离目标 3.2 km、离召唤点 3.4 km，80~95 s 才就位。现取刚够直线进场的距离：
	 * 对地机放出时 ≥ 0.9×1700 = 1530 m，在 GaPlanner DIVE_START 1500 与 APPROACH 1.5×ORBIT_RADIUS 1200 之外；制空机 2 km；直升机贴着 AGM 窗。
	 */
	public static final double SETUP_JET = 1700, SETUP_FIGHTER = 2000, SETUP_HELI = 1100;
	/**
	 * 就位判据：从目标看本机的方位与所选方向差 ≤ {@link #SETUP_TOL}，且离目标 ≥ 就位距离的 {@link #SETUP_MIN} 倍。不再等机头朝目标（RW-3b）：
	 * 那要绕就位点盘一整圈、越飞越远；放出目标后规划器自己转向目标直线进场，转弯半径内仍在这一侧。
	 */
	public static final double SETUP_TOL = Math.toRadians(25), SETUP_MIN = 0.9;
	/** 就位最长（s），到点仍未就位就照常打（不让呼叫卡死）；只有远处的呼叫点（制空机 6 km 外、绕到对面）才会用到。 */
	public static final double SETUP_GIVE_UP = 150;
	/** 绕行：航路点在目标外就位半径的圆上，每次最多比本机当前方位往所选方向多转这么多（不穿过目标上空去对面）。 */
	public static final double SETUP_STEP = Math.toRadians(60);

	/** 有效钟点 1..12（12 = 北，3 = 东，6 = 南，9 = 西，地图上方为北）；其它 = 不指定。 */
	public static boolean validHour(int hour) {
		return hour >= 1 && hour <= 12;
	}

	/** 从目标指向钟点 {@code hour} 那一侧的水平单位向量（世界坐标：北 = -Z、东 = +X）。 */
	public static TacV hourDir(int hour) {
		double a = Math.toRadians(30.0 * hour);
		return new TacV(Math.sin(a), 0, -Math.cos(a));
	}

	/** 就位点：目标往 {@code hour} 那一侧 {@code dist} 米。 */
	public static TacV setupPoint(TacV target, int hour, double dist) {
		TacV d = hourDir(hour);
		return new TacV(target.x + d.x * dist, target.y, target.z + d.z * dist);
	}

	/**
	 * 就位期间的巡逻中心：本机从目标看的方位离所选方向不超过 {@link #SETUP_STEP} 时就是就位点；更远时是同一圆上、往所选方向多转
	 * {@link #SETUP_STEP} 的点——本机沿圆弧绕过去，不从目标上空横穿到对面（正对面时顺时针绕）。
	 */
	public static TacV setupWaypoint(TacV target, TacV pos, int hour, double dist) {
		if (pos == null) return setupPoint(target, hour, dist);
		TacV off = pos.sub(target).flat();
		if (off.len() < 1) return setupPoint(target, hour, dist);
		double cur = Math.atan2(off.x, -off.z), goal = Math.toRadians(30.0 * hour);
		double d = Math.atan2(Math.sin(goal - cur), Math.cos(goal - cur));
		if (Math.abs(d) <= SETUP_STEP) return setupPoint(target, hour, dist);
		double a = cur + (d >= 0 ? SETUP_STEP : -SETUP_STEP);
		return new TacV(target.x + Math.sin(a) * dist, target.y, target.z - Math.cos(a) * dist);
	}

	/** 已在 {@code hour} 那一侧就位：方位差 ≤ {@link #SETUP_TOL}、离目标 ≥ {@code dist}×{@link #SETUP_MIN}（机头朝哪都行）。 */
	public static boolean onSide(TacV target, TacV pos, int hour, double dist) {
		if (target == null || pos == null || !validHour(hour)) return false;
		TacV off = pos.sub(target).flat();
		if (off.len() < dist * SETUP_MIN) return false;
		return off.unit().angle(hourDir(hour)) <= SETUP_TOL;
	}
}
