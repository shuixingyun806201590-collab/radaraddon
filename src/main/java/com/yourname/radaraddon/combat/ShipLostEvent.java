package com.yourname.radaraddon.combat;

import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.eventbus.api.Event;

/** 服务端只读通知：船沉没、被丢弃或被船坞删除。不可取消。 */
public class ShipLostEvent extends Event {
	public final ServerLevel level;
	public final long targetShipId;
	public final ShipLostReason reason;
	public final long attackerShipId;
	public final long gameTime;

	public ShipLostEvent(ServerLevel level, long targetShipId, ShipLostReason reason, long attackerShipId, long gameTime) {
		this.level = level;
		this.targetShipId = targetShipId;
		this.reason = reason == null ? ShipLostReason.UNKNOWN : reason;
		this.attackerShipId = attackerShipId;
		this.gameTime = gameTime;
	}
}
