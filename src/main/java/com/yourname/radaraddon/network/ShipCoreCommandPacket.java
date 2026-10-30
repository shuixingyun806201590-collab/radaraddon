package com.yourname.radaraddon.network;

import com.yourname.radaraddon.ai.ship.ShipOrder;
import com.yourname.radaraddon.ai.ship.ShipRoe;
import com.yourname.radaraddon.ai.ship.core.ShipCoreBlockEntity;
import com.yourname.radaraddon.vs2.ShipBlockAccess;
import com.yourname.radaraddon.vs2.VsShipCache;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * C2S (ext channel, protocol 7, SH-3; 8: the draft, SH-4): a change to a ship AI core from its screen. The server takes it only from the core's owner or an
 * operator standing within reach (ShipBlockAccess.isPlayerNear), and only for a loaded core (ExistingBlockEntities, never getBlockEntity
 * on an unloaded shipyard chunk). Fields: on/off, order, rules of engagement, patrol radius, engage-unset switch, the GOTO point, the
 * patrol centre (here, or given), claiming an ownerless core. Top-level class.
 */
public final class ShipCoreCommandPacket {
	public static final int F_ON = 0, F_ORDER = 1, F_ROE = 2, F_RADIUS = 3, F_UNSET = 4, F_GOAL = 5, F_CENTRE_HERE = 6, F_CENTRE = 7, F_CLAIM = 8, F_DRAFT = 9;

	public final BlockPos pos;
	public final int field, value, x, z;

	public ShipCoreCommandPacket(BlockPos pos, int field, int value, int x, int z) {
		this.pos = pos;
		this.field = field;
		this.value = value;
		this.x = x;
		this.z = z;
	}

	public static void encode(ShipCoreCommandPacket p, FriendlyByteBuf buf) {
		buf.writeBlockPos(p.pos);
		buf.writeByte(p.field);
		buf.writeInt(p.value);
		buf.writeInt(p.x);
		buf.writeInt(p.z);
	}

	public static ShipCoreCommandPacket decode(FriendlyByteBuf buf) {
		return new ShipCoreCommandPacket(buf.readBlockPos(), buf.readUnsignedByte(), buf.readInt(), buf.readInt(), buf.readInt());
	}

	public static void handle(ShipCoreCommandPacket pkt, Supplier<NetworkEvent.Context> ctx) {
		ctx.get().enqueueWork(new ShipCoreCommandWork(pkt, ctx.get().getSender()));
		ctx.get().setPacketHandled(true);
	}

	/** Applies one packet on the server thread; false when refused (no core, out of reach, not the owner). */
	public static boolean apply(ShipCoreCommandPacket pkt, ServerPlayer sender) {
		if (sender == null || pkt.pos == null || !(sender.level() instanceof ServerLevel sl)) return false;
		BlockEntity be = ExistingBlockEntities.get(sl, pkt.pos);
		if (!(be instanceof ShipCoreBlockEntity core)) return false;
		if (!ShipBlockAccess.isPlayerNear(sender, sl, pkt.pos, 12.0)) return false;
		boolean op = sender.hasPermissions(2);
		boolean owner = core.owner() != null && core.owner().equals(sender.getUUID());
		if (pkt.field == F_CLAIM) {
			if (core.owner() != null && !op) return false;
			core.setOwner(sender.getUUID());
			return true;
		}
		if (!owner && !op) return false;
		switch (pkt.field) {
			case F_ON -> core.setOn(pkt.value != 0);
			case F_ORDER -> core.setOrder(ShipOrder.of(pkt.value));
			case F_ROE -> core.setRoe(ShipRoe.of(pkt.value));
			case F_RADIUS -> core.setRadius(pkt.value);
			case F_DRAFT -> core.setDraft(pkt.value);
			case F_UNSET -> core.setEngageUnset(pkt.value != 0);
			case F_GOAL -> core.setGoal(pkt.x, pkt.z);
			case F_CENTRE -> core.setCentre(pkt.x, pkt.z);
			case F_CENTRE_HERE -> {
				Vec3 here = VsShipCache.getBlockWorldPos(sl, pkt.pos);
				core.setCentre((int) Math.floor(here.x), (int) Math.floor(here.z));
			}
			default -> {
				return false;
			}
		}
		return true;
	}
}
