package com.yourname.radaraddon.combat;

/** 同一 tick 合并后的一条损伤，等待心跳末尾发出。 */
public final class ShipDamageNote {
	public final long tick;
	public final long targetShipId;
	public final long attackerShipId;
	public final String playerId;
	public final String sourceType;
	public final ShipDamageKind kind;
	public final double amount;
	/** Part of amount still due on the aircraft health bar. Other listeners keep the full receipt. */
	public final double airframeAmount;

	public ShipDamageNote(long tick, long targetShipId, long attackerShipId, String playerId,
			String sourceType, ShipDamageKind kind, double amount) {
		this(tick, targetShipId, attackerShipId, playerId, sourceType, kind, amount, amount);
	}

	public ShipDamageNote(long tick, long targetShipId, long attackerShipId, String playerId,
			String sourceType, ShipDamageKind kind, double amount, double airframeAmount) {
		this.tick = tick;
		this.targetShipId = targetShipId;
		this.attackerShipId = attackerShipId;
		this.playerId = playerId == null ? "" : playerId;
		this.sourceType = sourceType == null ? "" : sourceType;
		this.kind = kind == null ? ShipDamageKind.MASS_FRACTION : kind;
		this.amount = amount;
		this.airframeAmount = airframeAmount;
	}
}
