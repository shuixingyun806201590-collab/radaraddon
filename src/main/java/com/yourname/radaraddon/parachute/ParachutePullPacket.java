package com.yourname.radaraddon.parachute;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Zero requests the worn pack. An expired seat request must never spend a pack use. */
public record ParachutePullPacket(int seatId) {
	public static void encode(ParachutePullPacket p, FriendlyByteBuf buf) {
		buf.writeVarInt(p.seatId);
	}

	public static ParachutePullPacket decode(FriendlyByteBuf buf) {
		return new ParachutePullPacket(buf.readVarInt());
	}

	public static void handle(ParachutePullPacket p, Supplier<NetworkEvent.Context> ctx) {
		ctx.get().enqueueWork(() -> {
			ServerPlayer sender = ctx.get().getSender();
			if (sender != null) {
				if (p.seatId == 0) ParachutePacks.pull(sender, false);
				else EjectionReserve.pull(sender, p.seatId);
			}
		});
		ctx.get().setPacketHandled(true);
	}
}
