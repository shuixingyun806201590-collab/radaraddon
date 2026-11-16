package com.yourname.radaraddon.airc.game;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Optional;

/**
 * AIRC-3: the air chambers' own channel {@code radaraddon:airc} (the main channel is full; new features take their own).
 * Protocol 1: 0 = {@link AircWaterPacket} (server to client: the water in a ship's pools, to the players near the ship).
 * A change of a message's fields, number or meaning raises the protocol.
 */
public final class AircNetwork {
	private static final String PROTOCOL = "1";
	public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(new ResourceLocation("radaraddon", "airc"), () -> PROTOCOL, PROTOCOL::equals, PROTOCOL::equals);
	private static boolean ready;

	private AircNetwork() {
	}

	public static String protocol() {
		return PROTOCOL;
	}

	public static void register() {
		if (ready) return;
		ready = true;
		CHANNEL.registerMessage(0, AircWaterPacket.class, AircWaterPacket::encode, AircWaterPacket::decode, AircWaterPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
	}

	public static void sendTo(ServerPlayer player, AircWaterPacket packet) {
		CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
	}
}
