package com.yourname.radaraddon.network;

import com.yourname.radaraddon.island.AiIslandCommands;
import com.yourname.radaraddon.island.AiIslandOps;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class AiIslandActionPacket {
	public final long key;
	public final AiIslandOps.Action action;

	public AiIslandActionPacket(long key, AiIslandOps.Action action) {
		this.key = key;
		this.action = action;
	}

	public static void encode(AiIslandActionPacket pkt, FriendlyByteBuf buf) {
		buf.writeLong(pkt.key);
		buf.writeEnum(pkt.action);
	}

	public static AiIslandActionPacket decode(FriendlyByteBuf buf) {
		return new AiIslandActionPacket(buf.readLong(), buf.readEnum(AiIslandOps.Action.class));
	}

	public static void handle(AiIslandActionPacket pkt, Supplier<NetworkEvent.Context> ctx) {
		ctx.get().enqueueWork(() -> {
			ServerPlayer player = ctx.get().getSender();
			if (player == null || !AiIslandOps.isOp(player)) return;
			String msg = AiIslandOps.action(player.serverLevel(), player, pkt.key, pkt.action);
			player.displayClientMessage(Component.literal(msg), false);
			AiIslandCommands.sync(player, pkt.key, false);
		});
		ctx.get().setPacketHandled(true);
	}
}
