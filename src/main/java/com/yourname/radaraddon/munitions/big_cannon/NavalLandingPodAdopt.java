package com.yourname.radaraddon.munitions.big_cannon;

/**
 * 出膛登陆仓（炮弹块没带 PodId）认领座舱的规则：只在出膛那一刻、只认本门炮。顶层类，禁止内部类型。
 */
public final class NavalLandingPodAdopt {

	/** 拿不到开火上下文时：出膛仓须在座舱跟踪的炮装配体包围盒外扩这么多格以内。 */
	public static final double OWN_CANNON_REACH = 4.0;

	private NavalLandingPodAdopt() {}

	/** 没有 PodId、刚出膛（不是之后每 tick 重试）、不是体验仓，才允许认领。 */
	public static boolean mayAdopt(boolean hasPodId, boolean atSpawn, boolean experienceRide) {
		return !hasPodId && atSpawn && !experienceRide;
	}

	/**
	 * @param trackedContraptionId 座舱正在跟随的炮装配体 id（0 = 没跟着炮）
	 * @param firingContraptionId  正在 fireShot 的炮装配体 id（0 = 不知道）
	 * @param podWithinTrackedReach 出膛仓在座舱所跟炮的包围盒外扩 {@link #OWN_CANNON_REACH} 格内
	 */
	public static boolean isOwnCannon(int trackedContraptionId, int firingContraptionId, boolean podWithinTrackedReach) {
		if (trackedContraptionId == 0) {
			return false;
		}
		if (firingContraptionId != 0) {
			return trackedContraptionId == firingContraptionId;
		}
		return podWithinTrackedReach;
	}
}
