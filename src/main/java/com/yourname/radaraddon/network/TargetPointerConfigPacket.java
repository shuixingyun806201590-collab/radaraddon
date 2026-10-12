package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.TargetPointerOps;
import com.yourname.radaraddon.block.entity.TargetPointerBlockEntity;
import com.yourname.radaraddon.bread.cannon.MountedTargetPointerContraption;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.network.NetworkEvent;
import rbasamoyai.createbigcannons.cannon_control.contraption.PitchOrientedContraptionEntity;

import java.util.function.Supplier;

/** 目标指示方块：IFF + 火力频道 + 照射。包末尾追加。 */
public class TargetPointerConfigPacket {

	public final BlockPos pos;
	public final int entityId;
	public final int iff;
	public final int pri;
	public final boolean lase;

	public TargetPointerConfigPacket(BlockPos pos, int entityId, int iff, int pri, boolean lase) {
		this.pos = pos == null ? BlockPos.ZERO : pos.immutable();
		this.entityId = entityId;
		this.iff = iff;
		this.pri = pri;
		this.lase = lase;
	}

	public static void encode(TargetPointerConfigPacket pkt, FriendlyByteBuf buf) {
		buf.writeBlockPos(pkt.pos);
		buf.writeVarInt(pkt.entityId);
		buf.writeVarInt(pkt.iff);
		buf.writeByte(pkt.pri);
		buf.writeBoolean(pkt.lase);
	}

	public static TargetPointerConfigPacket decode(FriendlyByteBuf buf) {
		return new TargetPointerConfigPacket(
				buf.readBlockPos(),
				buf.readVarInt(),
				buf.readVarInt(),
				buf.readByte(),
				buf.readBoolean());
	}

	public static void handle(TargetPointerConfigPacket pkt, Supplier<NetworkEvent.Context> ctx) {
		ctx.get().enqueueWork(() -> {
			ServerPlayer sender = ctx.get().getSender();
			if (sender == null || !(sender.level() instanceof ServerLevel sl)) {
				return;
			}
			if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) {
				return;
			}
			if (pkt.entityId != 0) {
				applyMounted(sender, sl, pkt);
			} else {
				applyWorld(sender, sl, pkt);
			}
		});
		ctx.get().setPacketHandled(true);
	}

	private static void applyWorld(ServerPlayer sender, ServerLevel sl, TargetPointerConfigPacket pkt) {
		if (!NetworkGuards.requireNearBlock(sender, pkt.pos)) {
			return;
		}
		BlockState state = sl.getBlockState(pkt.pos);
		if (!TargetPointerOps.isPointer(state)) {
			return;
		}
		BlockEntity be = ExistingBlockEntities.sensorAt(sl, pkt.pos);
		if (be == null) {
			return;
		}
		TargetPointerOps.write(be, pkt.iff, pkt.pri, pkt.lase);
		if (!(be instanceof TargetPointerBlockEntity)) {
			sl.sendBlockUpdated(pkt.pos, state, state, 3);
		}
		ack(sender, pkt);
	}

	private static void applyMounted(ServerPlayer sender, ServerLevel sl, TargetPointerConfigPacket pkt) {
		Entity e = sl.getEntity(pkt.entityId);
		if (!(e instanceof PitchOrientedContraptionEntity poce)) {
			return;
		}
		if (sender.distanceToSqr(poce) > NetworkGuards.DEFAULT_BLOCK_RANGE * NetworkGuards.DEFAULT_BLOCK_RANGE) {
			return;
		}
		if (!(poce.getContraption() instanceof MountedTargetPointerContraption c)) {
			return;
		}
		BlockEntity be = TargetPointerOps.mountedBe(c);
		if (be == null) {
			return;
		}
		TargetPointerOps.write(be, pkt.iff, pkt.pri, pkt.lase);
		TargetPointerOps.persistMounted(poce, c, be);
		ack(sender, pkt);
	}

	private static void ack(ServerPlayer sender, TargetPointerConfigPacket pkt) {
		int pri = TargetPointerOps.clampPri(pkt.pri);
		if (pkt.iff == 0) {
			sender.sendSystemMessage(Component.literal(
					"§e目标指示 IFF 已清除 · CH " + pri + (pkt.lase ? " · LASE" : " · STBY")));
		} else {
			sender.sendSystemMessage(Component.literal(String.format(
					"§a目标指示 IFF %04d · CH %d%s",
					pkt.iff, pri, pkt.lase ? " · LASE" : " · STBY")));
		}
	}
}
