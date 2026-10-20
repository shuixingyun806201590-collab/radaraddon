package com.yourname.radaraddon.ai;

/** 船消失后放掉它占着的目标，也放掉别人对它的预约。 */
public final class WingReassign {
	private WingReassign() {
	}

	public static void onLost(String world, long shipId) {
		if (world == null || shipId <= 0L) return;
		TargetReservations.releaseShip(world, shipId);
		TargetReservations.releaseTarget(world, shipId);
		TacticalUtility.clearShip(world, shipId);
	}
}
