package com.yourname.radaraddon.parachute;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Optional;

/**
 * PC-6: the paratrooper pack's own channel {@code radaraddon:parachute} (the main channel is full; new features take
 * their own channel). Protocol 2 adds id 1 (distant canopy snapshots). Protocol 1: id 0 {@link ParachutePullPacket} (C2S, no fields: pull the worn T-5 pack - an empty
 * hand's right click in the air, a right click on a block while falling, or the "pull pack" key). Changing a packet's
 * fields, ids or meaning bumps the protocol. Registered from RadarAddonMod's common setup. Top-level class.
 */
public final class ParachuteNetwork {
	private static final String PROTOCOL = "2";
	public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
			new ResourceLocation("radaraddon", "parachute"), () -> PROTOCOL, PROTOCOL::equals, PROTOCOL::equals);
	private static boolean ready;

	private ParachuteNetwork() {}

	public static String protocol() {
		return PROTOCOL;
	}

	public static void register() {
		if (ready) {
			return;
		}
		ready = true;
		CHANNEL.registerMessage(0, ParachutePullPacket.class, ParachutePullPacket::encode, ParachutePullPacket::decode,
				ParachutePullPacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(1,RetroViewPacket.class,RetroViewPacket::encode,RetroViewPacket::decode,
                RetroViewPacket::handle,Optional.of(NetworkDirection.PLAY_TO_CLIENT));
	}

	/** Client: ask the server to pull the worn pack (it checks everything again). */
	public static void pull() {
		CHANNEL.sendToServer(new ParachutePullPacket());
	}
}
