package com.yourname.radaraddon.combat;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.eventbus.api.Event;

/** 服务端只读通知：某船本 tick 受到的一批同类损伤。不可取消。 */
public class ShipDamageEvent extends Event {
	public final ServerLevel level;
	public final long targetShipId;
	public final long attackerShipId;
	public final ServerPlayer attackerPlayer;
	public final String sourceEntityType;
	public final ShipDamageKind kind;
	public final double amount;
	public final long gameTime;

	public ShipDamageEvent(ServerLevel level, long targetShipId, long attackerShipId, ServerPlayer attackerPlayer,
			String sourceEntityType, ShipDamageKind kind, double amount, long gameTime) {
		this.level = level;
		this.targetShipId = targetShipId;
		this.attackerShipId = attackerShipId;
		this.attackerPlayer = attackerPlayer;
		this.sourceEntityType = sourceEntityType == null ? "" : sourceEntityType;
		this.kind = kind == null ? ShipDamageKind.MASS_FRACTION : kind;
		this.amount = amount;
		this.gameTime = gameTime;
	}
}
