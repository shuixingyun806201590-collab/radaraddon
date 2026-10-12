package com.yourname.radaraddon.network;

import com.yourname.radaraddon.island.AiIslandCommands;
import com.yourname.radaraddon.island.AiIslandOps;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** OP 站在岛上请求打开编辑器。空包。 */
public class AiIslandOpenPacket {

	public AiIslandOpenPacket() {}

	public static void encode(AiIslandOpenPacket pkt, FriendlyByteBuf buf) {}

	public static AiIslandOpenPacket decode(FriendlyByteBuf buf) {
		return new AiIslandOpenPacket();
	}

	public static void handle(AiIslandOpenPacket pkt, Supplier<NetworkEvent.Context> ctx) {
		ctx.get().enqueueWork(() -> {
			ServerPlayer player = ctx.get().getSender();
			if (player == null || !AiIslandOps.isOp(player)) return;
			String err = AiIslandCommands.openFor(player, true);
			if (err != null) player.displayClientMessage(Component.literal(err), false);
		});
		ctx.get().setPacketHandled(true);
	}
}
