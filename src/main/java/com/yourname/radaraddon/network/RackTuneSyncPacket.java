package com.yourname.radaraddon.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class RackTuneSyncPacket {

	public final BlockPos pos;
	public final boolean bomb;
	public final boolean mine;
	public final int igniteTicks;
	public final int fuseTicks;
	public final float pitchDeg;
	public final int scatterAgl;
	public final int uncageTicks;
	public final float finalFovDeg;
	public final String call;

	public RackTuneSyncPacket(BlockPos pos, boolean bomb, boolean mine, int igniteTicks, int fuseTicks,
	                          float pitchDeg, int scatterAgl, int uncageTicks, float finalFovDeg, String call) {
		this.pos = pos;
		this.bomb = bomb;
		this.mine = mine;
		this.igniteTicks = igniteTicks;
		this.fuseTicks = fuseTicks;
		this.pitchDeg = pitchDeg;
		this.scatterAgl = scatterAgl;
		this.uncageTicks = uncageTicks;
		this.finalFovDeg = finalFovDeg;
		this.call = call == null ? "" : call;
	}

	public static void encode(RackTuneSyncPacket pkt, FriendlyByteBuf buf) {
		buf.writeBlockPos(pkt.pos);
		buf.writeBoolean(pkt.bomb);
		buf.writeBoolean(pkt.mine);
		buf.writeVarInt(pkt.igniteTicks);
		buf.writeVarInt(pkt.fuseTicks);
		buf.writeFloat(pkt.pitchDeg);
		buf.writeVarInt(pkt.scatterAgl);
		buf.writeVarInt(pkt.uncageTicks);
		buf.writeFloat(pkt.finalFovDeg);
		buf.writeUtf(pkt.call == null ? "" : pkt.call, com.yourname.radaraddon.aam.AamRackSettings.CALL_MAX);
	}

	public static RackTuneSyncPacket decode(FriendlyByteBuf buf) {
		return new RackTuneSyncPacket(buf.readBlockPos(), buf.readBoolean(), buf.readBoolean(),
				buf.readVarInt(), buf.readVarInt(), buf.readFloat(), buf.readVarInt(),
				buf.readVarInt(), buf.readFloat(),
				buf.readUtf(com.yourname.radaraddon.aam.AamRackSettings.CALL_MAX));
	}

	public static void handle(RackTuneSyncPacket pkt, Supplier<NetworkEvent.Context> ctx) {
		ctx.get().enqueueWork(() -> ClientGuiDispatch.call("rackTuneOpen", RackTuneSyncPacket.class, pkt));
		ctx.get().setPacketHandled(true);
	}
}
