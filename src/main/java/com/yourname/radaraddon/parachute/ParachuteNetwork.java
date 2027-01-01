package com.yourname.radaraddon.parachute;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Optional;

/** Protocol 3 adds private reserve state and binds each manual pull to its originating seat. */
public final class ParachuteNetwork {
	private static final String PROTOCOL = "3";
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
        CHANNEL.registerMessage(2,EjectionReservePacket.class,EjectionReservePacket::encode,EjectionReservePacket::decode,
                EjectionReservePacket::handle,Optional.of(NetworkDirection.PLAY_TO_CLIENT));
	}

	/** Client: ask the server to pull the worn pack (it checks everything again). */
	public static void pull() {
		pull(0);
	}

	public static void pull(int seatId) {
		CHANNEL.sendToServer(new ParachutePullPacket(seatId));
	}
}
