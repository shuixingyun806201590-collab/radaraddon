package com.yourname.radaraddon.network;

import com.yourname.radaraddon.island.AiIslandCommands;
import com.yourname.radaraddon.island.AiIslandOps;
import com.yourname.radaraddon.island.AiIslandSnapshot;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class AiIslandApplyPacket {
	public final long key;
	public final AiIslandSnapshot snapshot;

	public AiIslandApplyPacket(long key, AiIslandSnapshot snapshot) {
		this.key = key;
		this.snapshot = snapshot;
	}

	public static void encode(AiIslandApplyPacket pkt, FriendlyByteBuf buf) {
		buf.writeLong(pkt.key);
		pkt.snapshot.write(buf);
	}

	public static AiIslandApplyPacket decode(FriendlyByteBuf buf) {
		return new AiIslandApplyPacket(buf.readLong(), AiIslandSnapshot.read(buf));
	}

	public static void handle(AiIslandApplyPacket pkt, Supplier<NetworkEvent.Context> ctx) {
		ctx.get().enqueueWork(() -> {
			ServerPlayer player = ctx.get().getSender();
			if (player == null || !AiIslandOps.isOp(player)) return;
			String msg = AiIslandOps.apply(player.serverLevel(), player, pkt.key, pkt.snapshot);
			player.displayClientMessage(Component.literal(msg), false);
			AiIslandCommands.sync(player, pkt.key, false);
		});
		ctx.get().setPacketHandled(true);
	}
}
