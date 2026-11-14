package com.yourname.radaraddon.parachute;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Optional;

/**
 * PC-5 r5: the drag chute's own channel {@code radaraddon:drag_chute} (the main channel is full at 256 packets; new
 * features take their own channel). Protocol 1: {@link DragChuteHudPacket} (C2S, the airborne radar HUD's drag chute
 * key). Changing a packet's fields, ids or meaning bumps the protocol. Registered from ParachuteRegistry.register.
 * Top-level class.
 */
public final class DragChuteNetwork {
	private static final String PROTOCOL = "1";
	public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
			new ResourceLocation("radaraddon", "drag_chute"), () -> PROTOCOL, PROTOCOL::equals, PROTOCOL::equals);
	private static boolean ready;

	private DragChuteNetwork() {}

	public static String protocol() {
		return PROTOCOL;
	}

	public static void register() {
		if (ready) {
			return;
		}
		ready = true;
		CHANNEL.registerMessage(0, DragChuteHudPacket.class, DragChuteHudPacket::encode, DragChuteHudPacket::decode,
				DragChuteHudPacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
	}

	public static void sendToServer(DragChuteHudPacket pkt) {
		CHANNEL.sendToServer(pkt);
	}
}
