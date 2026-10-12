package com.yourname.radaraddon.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class AiEsmSyncPacket {
	public final BlockPos pos;
	public final int interceptCdTicks;
	public final int interceptSalvo;
	public final int interceptCdLeft;
	public final int interceptBurstLeft;

	public AiEsmSyncPacket(BlockPos pos, int interceptCdTicks, int interceptSalvo,
						   int interceptCdLeft, int interceptBurstLeft) {
		this.pos = pos;
		this.interceptCdTicks = interceptCdTicks;
		this.interceptSalvo = interceptSalvo;
		this.interceptCdLeft = interceptCdLeft;
		this.interceptBurstLeft = interceptBurstLeft;
	}

	public static void encode(AiEsmSyncPacket pkt, FriendlyByteBuf buf) {
		buf.writeBlockPos(pkt.pos);
		buf.writeVarInt(pkt.interceptCdTicks);
		buf.writeVarInt(pkt.interceptSalvo);
		buf.writeVarInt(pkt.interceptCdLeft);
		buf.writeVarInt(pkt.interceptBurstLeft);
	}

	public static AiEsmSyncPacket decode(FriendlyByteBuf buf) {
		return new AiEsmSyncPacket(buf.readBlockPos(), buf.readVarInt(), buf.readVarInt(),
				buf.readVarInt(), buf.readVarInt());
	}

	public static void handle(AiEsmSyncPacket pkt, Supplier<NetworkEvent.Context> ctx) {
		ctx.get().enqueueWork(() -> SafeClientDispatch.run("aiEsmSync", AiEsmSyncPacket.class, pkt));
		ctx.get().setPacketHandled(true);
	}
}
