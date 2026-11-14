package com.yourname.radaraddon.parachute;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * PC-6, C2S on {@code radaraddon:parachute} (protocol 1), no fields: the jumper pulls his worn T-5 pack by hand. The
 * server checks it all again on its own thread ({@link ParachutePacks#pull}: worn, free to open, not cooling down); a
 * repeat does nothing (riding by then, or the cooldown). Top-level class.
 */
public final class ParachutePullPacket {
	public ParachutePullPacket() {}

	public static void encode(ParachutePullPacket p, FriendlyByteBuf buf) {
	}

	public static ParachutePullPacket decode(FriendlyByteBuf buf) {
		return new ParachutePullPacket();
	}

	public static void handle(ParachutePullPacket p, Supplier<NetworkEvent.Context> ctx) {
		ctx.get().enqueueWork(() -> {
			ServerPlayer sender = ctx.get().getSender();
			if (sender != null) {
				ParachutePacks.pull(sender, false);
			}
		});
		ctx.get().setPacketHandled(true);
	}
}
