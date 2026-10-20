package com.yourname.radaraddon.combat;

/**
 * 攻击者只来自两处：弹体 owner 所在船，或已有的发射船记录。
 * 都没有就返回 0，不根据落点猜测。
 */
public final class ShipDamageAttacker {
	private ShipDamageAttacker() {
	}

	public static long resolve(long ownerShipId, long launchShipId) {
		if (ownerShipId > 0L) return ownerShipId;
		if (launchShipId > 0L) return launchShipId;
		return 0L;
	}
}
