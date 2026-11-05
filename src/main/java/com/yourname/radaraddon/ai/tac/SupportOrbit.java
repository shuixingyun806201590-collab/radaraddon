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
}
