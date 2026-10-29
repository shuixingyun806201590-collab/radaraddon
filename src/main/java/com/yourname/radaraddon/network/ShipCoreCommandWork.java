package com.yourname.radaraddon.network;

import net.minecraft.server.level.ServerPlayer;

/** ShipCoreCommandPacket's server-thread work (a top-level Runnable, no lambda). */
public final class ShipCoreCommandWork implements Runnable {
	private final ShipCoreCommandPacket pkt;
	private final ServerPlayer sender;

	public ShipCoreCommandWork(ShipCoreCommandPacket pkt, ServerPlayer sender) {
		this.pkt = pkt;
		this.sender = sender;
	}

	@Override
	public void run() {
		ShipCoreCommandPacket.apply(pkt, sender);
	}
}
