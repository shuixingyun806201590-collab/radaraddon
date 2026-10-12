package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.AIMissileBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class AiMissileConfigPacket {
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

	public AiMissileConfigPacket(BlockPos pos, int kindId, float hePower, int lockTicks, double minRange, double maxRange,
								 int cooldownTicks, int salvo, boolean vls, boolean seaSkimming) {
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
	}

	public static void encode(AiMissileConfigPacket pkt, FriendlyByteBuf buf) {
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
	}

	public static AiMissileConfigPacket decode(FriendlyByteBuf buf) {
		return new AiMissileConfigPacket(buf.readBlockPos(), buf.readVarInt(), buf.readFloat(), buf.readVarInt(),
				buf.readDouble(), buf.readDouble(), buf.readVarInt(), buf.readVarInt(), buf.readBoolean(), buf.readBoolean());
	}

	public static void handle(AiMissileConfigPacket pkt, Supplier<NetworkEvent.Context> ctx) {
		ctx.get().enqueueWork(() -> {
			var sender = ctx.get().getSender();
			if (sender == null) return;
			if (!NetworkGuards.requireNearBlock(sender, pkt.pos)) return;
			var level = sender.level();
			if (level == null || level.isClientSide) return;
			BlockEntity be = level.getBlockEntity(pkt.pos);
			if (be instanceof AIMissileBlockEntity ai) {
				ai.applyConfig(pkt.kindId, pkt.hePower, pkt.lockTicks, pkt.minRange, pkt.maxRange,
						pkt.cooldownTicks, pkt.salvo, pkt.vls, pkt.seaSkimming);
			}
		});
		ctx.get().setPacketHandled(true);
	}
}
