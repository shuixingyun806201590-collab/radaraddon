package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.AIESMBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class AiEsmConfigPacket {
	public final BlockPos pos;
	public final int interceptCdTicks;
	public final int interceptSalvo;

	public AiEsmConfigPacket(BlockPos pos, int interceptCdTicks, int interceptSalvo) {
		this.pos = pos;
		this.interceptCdTicks = interceptCdTicks;
		this.interceptSalvo = interceptSalvo;
	}

	public static void encode(AiEsmConfigPacket pkt, FriendlyByteBuf buf) {
		buf.writeBlockPos(pkt.pos);
		buf.writeVarInt(pkt.interceptCdTicks);
		buf.writeVarInt(pkt.interceptSalvo);
	}

	public static AiEsmConfigPacket decode(FriendlyByteBuf buf) {
		return new AiEsmConfigPacket(buf.readBlockPos(), buf.readVarInt(), buf.readVarInt());
	}

	public static void handle(AiEsmConfigPacket pkt, Supplier<NetworkEvent.Context> ctx) {
		ctx.get().enqueueWork(() -> {
			var sender = ctx.get().getSender();
			if (sender == null) return;
			if (!NetworkGuards.requireNearBlock(sender, pkt.pos)) return;
			var level = sender.level();
			if (level == null || level.isClientSide) return;
			var be = com.yourname.radaraddon.world.ExistingBlockEntities.sensorAt(level, pkt.pos);
			if (be instanceof AIESMBlockEntity ai) {
				ai.applyInterceptConfig(pkt.interceptCdTicks, pkt.interceptSalvo);
			}
		});
		ctx.get().setPacketHandled(true);
	}
}
