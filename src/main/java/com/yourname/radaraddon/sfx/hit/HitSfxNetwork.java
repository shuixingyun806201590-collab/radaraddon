package com.yourname.radaraddon.sfx.hit;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

/** SFX-HIT-1: own channel radaraddon:hitsfx (main channel and ext untouched). Both sides need the same jar. */
public final class HitSfxNetwork {
	/** 1: HitSfxBatchPacket (SFX-HIT-1). 2: each event + ship anchor, direction, normal (VFX-HIT-1). 3: + face, exit (VFX-HIT-2). 4: vehicle domain in the origin byte. */
	private static final String PROTOCOL = "4";
	public static String protocol() { return PROTOCOL; }
	public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
			new ResourceLocation("radaraddon", "hitsfx"), () -> PROTOCOL, PROTOCOL::equals, PROTOCOL::equals);
	private static boolean ready;

	private HitSfxNetwork() {}

	public static void register() {
		if (ready) return;
		ready = true;
		CHANNEL.registerMessage(0, HitSfxBatchPacket.class, HitSfxBatchPacket::encode, HitSfxBatchPacket::decode,
				HitSfxBatchPacket::handle, java.util.Optional.of(NetworkDirection.PLAY_TO_CLIENT));
	}

	public static void send(ServerPlayer player, HitSfxBatchPacket p) {
		CHANNEL.sendTo(p, player.connection.connection, NetworkDirection.PLAY_TO_CLIENT);
	}
}
