package com.yourname.radaraddon.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class AiMissileSyncPacket {
	public final BlockPos pos;
	public final int kindId;
	public final float hePower;
	public final int lockTicks;
	public final double minRange;
	public final double maxRange;
	public final int cooldownTicks;
	public final int salvo;
	public final boolean vls;
	public final boolean seaSkimming;
	public final int status;
	public final int cooldownLeft;
	public final int lockLeft;
	public final long targetShipId;

	public AiMissileSyncPacket(BlockPos pos, int kindId, float hePower, int lockTicks, double minRange, double maxRange,
							   int cooldownTicks, int salvo, boolean vls, boolean seaSkimming,
							   int status, int cooldownLeft, int lockLeft, long targetShipId) {
		this.pos = pos;
		this.kindId = kindId;
		this.hePower = hePower;
		this.lockTicks = lockTicks;
		this.minRange = minRange;
		this.maxRange = maxRange;
		this.cooldownTicks = cooldownTicks;
		this.salvo = salvo;
		this.vls = vls;
		this.seaSkimming = seaSkimming;
		this.status = status;
		this.cooldownLeft = cooldownLeft;
		this.lockLeft = lockLeft;
		this.targetShipId = targetShipId;
	}

	public static void encode(AiMissileSyncPacket pkt, FriendlyByteBuf buf) {
		buf.writeBlockPos(pkt.pos);
		buf.writeVarInt(pkt.kindId);
		buf.writeFloat(pkt.hePower);
		buf.writeVarInt(pkt.lockTicks);
		buf.writeDouble(pkt.minRange);
		buf.writeDouble(pkt.maxRange);
		buf.writeVarInt(pkt.cooldownTicks);
		buf.writeVarInt(pkt.salvo);
		buf.writeBoolean(pkt.vls);
		buf.writeBoolean(pkt.seaSkimming);
		buf.writeVarInt(pkt.status);
		buf.writeVarInt(pkt.cooldownLeft);
		buf.writeVarInt(pkt.lockLeft);
		buf.writeLong(pkt.targetShipId);
	}

	public static AiMissileSyncPacket decode(FriendlyByteBuf buf) {
		return new AiMissileSyncPacket(buf.readBlockPos(), buf.readVarInt(), buf.readFloat(), buf.readVarInt(),
				buf.readDouble(), buf.readDouble(), buf.readVarInt(), buf.readVarInt(), buf.readBoolean(), buf.readBoolean(),
				buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readLong());
	}

	public static void handle(AiMissileSyncPacket pkt, Supplier<NetworkEvent.Context> ctx) {
		ctx.get().enqueueWork(() -> SafeClientDispatch.run("aiMissileSync", AiMissileSyncPacket.class, pkt));
		ctx.get().setPacketHandled(true);
	}
}
