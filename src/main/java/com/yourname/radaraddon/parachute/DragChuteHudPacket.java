package com.yourname.radaraddon.parachute;

import com.yourname.radaraddon.block.entity.AirborneRadarBlockEntity;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * PC-5 r5, C2S on {@code radaraddon:drag_chute} (protocol 1): the airborne radar HUD's drag chute key - pos = the
 * airborne radar console. The radar is found, and the player checked to be at it, as the catapult channel's HUD actions
 * do (CatapultActionPacket); then DragChuteHud.pull on that radar's aircraft. Top-level class.
 */
public final class DragChuteHudPacket {
	public final BlockPos pos;

	public DragChuteHudPacket(BlockPos pos) {
		this.pos = pos;
	}

	public static void encode(DragChuteHudPacket p, FriendlyByteBuf buf) {
		buf.writeBlockPos(p.pos);
	}

	public static DragChuteHudPacket decode(FriendlyByteBuf buf) {
		return new DragChuteHudPacket(buf.readBlockPos());
	}

	public static void handle(DragChuteHudPacket pkt, Supplier<NetworkEvent.Context> ctx) {
		ctx.get().enqueueWork(() -> {
			ServerPlayer sender = ctx.get().getSender();
			if (sender == null || pkt.pos == null) {
				return;
			}
			BlockEntity be = ExistingBlockEntities.radarAction(sender, pkt.pos);
			if (!(be instanceof AirborneRadarBlockEntity)) {
				AirborneRadarBlockEntity held = AirborneRadarBlockEntity.heldFor(sender.getUUID());
				if (held != null) {
					be = held;
				}
			}
			boolean held = be instanceof AirborneRadarBlockEntity radar && radar == AirborneRadarBlockEntity.heldFor(sender.getUUID());
			if (be instanceof AirborneRadarBlockEntity && (held || ExistingBlockEntities.radarActionNear(sender, pkt.pos, be))) {
				DragChuteHud.pull(sender, be);
			}
		});
		ctx.get().setPacketHandled(true);
	}
}
