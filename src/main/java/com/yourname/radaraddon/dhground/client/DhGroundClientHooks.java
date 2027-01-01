package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundTilesPacket;

/** PL-024 B: where packets of the rough-ground channel reach client code (by name, see SafeClientDispatch). */
public final class DhGroundClientHooks {
	private DhGroundClientHooks() {
	}

	public static void landscape(com.yourname.radaraddon.dhground.DhGroundLandscapePacket packet) {
		DhGroundLandmarks.packet = packet;
	}

	public static void tiles(DhGroundTilesPacket m) {
		DhGroundClient.tiles(m);
	}

	/** FM2-1b: true columns, for the mesh to lay in (DhGroundTruthClient). */
	public static void truth(com.yourname.radaraddon.dhground.DhGroundTruthPacket m) {
		if (DhGroundMesh.on()) DhGroundTruthClient.received(m);
	}
    public static void radius(com.yourname.radaraddon.dhground.DhGroundRadiusPacket m) {
        DhGroundFlightRadius.received(m);
    }

    public static void objects(com.yourname.radaraddon.dhground.DhGroundObjectDelivery delivery) {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        if (mc.getConnection() == null || mc.getConnection().getConnection() != delivery.connection()) return;
        com.yourname.radaraddon.dhground.DhGroundObjectPacket packet = delivery.packet();
        DhGroundObjectClient.accept(packet.dimension, packet.epoch, packet.subscription, packet.chunk);
    }
}

