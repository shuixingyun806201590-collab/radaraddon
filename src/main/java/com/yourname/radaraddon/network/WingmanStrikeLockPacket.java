package com.yourname.radaraddon.network;

import com.yourname.radaraddon.wingman.WingmanOps;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 空中打击锁定：VS / 实体 / 地面点。顶层包，禁止内部 record。
 * kind: 0=ship, 1=entity, 2=ground
 */
public class WingmanStrikeLockPacket {

	public static final int KIND_SHIP = 0;
	public static final int KIND_ENTITY = 1;
	public static final int KIND_GROUND = 2;
	public static final int KIND_FOLLOW = 3;

	public final BlockPos pos;
	public final int kind;
	public final long shipId;
	public final int entityId;
	public final double x;
	public final double y;
	public final double z;

	public WingmanStrikeLockPacket(BlockPos pos, int kind, long shipId, int entityId, double x, double y, double z) {
		this.pos = pos;
		this.kind = kind;
		this.shipId = shipId;
		this.entityId = entityId;
		this.x = x;
		this.y = y;
		this.z = z;
	}

	public static WingmanStrikeLockPacket ship(BlockPos pos, long shipId) {
		return new WingmanStrikeLockPacket(pos, KIND_SHIP, shipId, 0, 0, 0, 0);
	}

	public static WingmanStrikeLockPacket entity(BlockPos pos, int entityId) {
		return new WingmanStrikeLockPacket(pos, KIND_ENTITY, 0L, entityId, 0, 0, 0);
	}

	public static WingmanStrikeLockPacket ground(BlockPos pos, Vec3 p) {
		return new WingmanStrikeLockPacket(pos, KIND_GROUND, 0L, 0, p.x, p.y, p.z);
	}

	public static WingmanStrikeLockPacket follow(BlockPos pos, long shipId) {
		return new WingmanStrikeLockPacket(pos, KIND_FOLLOW, shipId, 0, 0, 0, 0);
	}

	public static void encode(WingmanStrikeLockPacket p, FriendlyByteBuf buf) {
		buf.writeBlockPos(p.pos);
		buf.writeVarInt(p.kind);
		buf.writeLong(p.shipId);
		buf.writeVarInt(p.entityId);
		buf.writeDouble(p.x);
		buf.writeDouble(p.y);
		buf.writeDouble(p.z);
	}

	public static WingmanStrikeLockPacket decode(FriendlyByteBuf buf) {
		return new WingmanStrikeLockPacket(buf.readBlockPos(), buf.readVarInt(), buf.readLong(),
				buf.readVarInt(), buf.readDouble(), buf.readDouble(), buf.readDouble());
	}

	public static void handle(WingmanStrikeLockPacket pkt, Supplier<NetworkEvent.Context> ctx) {
		ctx.get().enqueueWork(() -> {
			ServerPlayer player = ctx.get().getSender();
			if (player == null) return;
			Vec3 ground = pkt.kind == KIND_GROUND ? new Vec3(pkt.x, pkt.y, pkt.z) : null;
			if (pkt.kind == KIND_FOLLOW) {
				WingmanOps.loyalFollow(player.serverLevel(), player, pkt.pos, pkt.shipId);
			} else {
				WingmanOps.strikeLock(player.serverLevel(), player, pkt.pos, pkt.kind, pkt.shipId, pkt.entityId, ground);
			}
		});
		ctx.get().setPacketHandled(true);
	}
}
