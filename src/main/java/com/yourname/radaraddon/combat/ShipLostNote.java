package com.yourname.radaraddon.combat;

/** 同一 tick 合并后的一条船丢失记录。 */
public final class ShipLostNote {
	public final long tick;
	public final long targetShipId;
	public final ShipLostReason reason;
	public final long attackerShipId;

	public ShipLostNote(long tick, long targetShipId, ShipLostReason reason, long attackerShipId) {
		this.tick = tick;
		this.targetShipId = targetShipId;
		this.reason = reason == null ? ShipLostReason.UNKNOWN : reason;
		this.attackerShipId = attackerShipId;
	}
}
