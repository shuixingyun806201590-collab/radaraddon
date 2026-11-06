package com.yourname.radaraddon.ai;

import com.yourname.radaraddon.deadlystrike.DsMissileShipAirframe;
import com.yourname.radaraddon.deadlystrike.DsPolicyStore;

/**
 * MS-ID 11-06: TAOV's AIPool.discard really went through (MixinAIPoolArenaKeep RETURN hook, every hull, ours or TAOV's). TAOV hands
 * the id out again for another blueprint, so what we keyed by this id about its missile-ship tenant goes now: the remembered host
 * names (DsPolicyStore), the missile-ship memory and learning lease (AiMissileShip), the airframe cache (DsMissileShipAirframe).
 * User 11-06: "导弹舰…它死后会随机给下一个ai套上垂发导弹攻击". Called by reflection from TAOV's class loader. Top-level class.
 */
public final class MissileShipReset {
	private MissileShipReset() {}

	public static void pooled(long shipId) {
		if (shipId <= 0L) return;
		DsPolicyStore.forgetHost(shipId);
		DsMissileShipAirframe.forget(shipId);
		AiMissileShip.forget(shipId);
	}
}
