package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.AirborneFcrBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 武器官装定 GPS 点或锁舰。 */
public class SetGpsAimPacket {
    public final BlockPos fcrPos;
    public final boolean clear;
    public final boolean hasPoint;
    public final double x, y, z;
    public final long shipId;

    public SetGpsAimPacket(BlockPos fcrPos, boolean clear, boolean hasPoint, double x, double y, double z, long shipId) {
        this.fcrPos = fcrPos;
        this.clear = clear;
        this.hasPoint = hasPoint;
        this.x = x;
        this.y = y;
        this.z = z;
        this.shipId = shipId;
    }

    public static SetGpsAimPacket clear(BlockPos pos) {
        return new SetGpsAimPacket(pos, true, false, 0, 0, 0, 0L);
    }

    public static SetGpsAimPacket point(BlockPos pos, Vec3 p) {
        return new SetGpsAimPacket(pos, false, true, p.x, p.y, p.z, 0L);
    }

    public static SetGpsAimPacket ship(BlockPos pos, long shipId) {
        return new SetGpsAimPacket(pos, false, false, 0, 0, 0, shipId);
    }

    public static void encode(SetGpsAimPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.fcrPos);
        buf.writeBoolean(p.clear);
        buf.writeBoolean(p.hasPoint);
        buf.writeDouble(p.x);
        buf.writeDouble(p.y);
        buf.writeDouble(p.z);
        buf.writeLong(p.shipId);
    }

    public static SetGpsAimPacket decode(FriendlyByteBuf buf) {
        return new SetGpsAimPacket(buf.readBlockPos(), buf.readBoolean(), buf.readBoolean(),
                buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readLong());
    }

    public static void handle(SetGpsAimPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player == null || !(player.level() instanceof ServerLevel sl)) return;
            if (!NetworkGuards.requireNearBlock(player, pkt.fcrPos, NetworkGuards.DEFAULT_BLOCK_RANGE)) return;
            if (com.yourname.radaraddon.wingman.WingmanOps.isStationBlock(sl, pkt.fcrPos)) {
                if (pkt.clear) {
                    com.yourname.radaraddon.wingman.WingmanOps.setGps(sl, player, pkt.fcrPos, null, 0L);
                    return;
                }
                if (pkt.hasPoint) {
                    com.yourname.radaraddon.wingman.WingmanOps.orderGoto(sl, player, pkt.fcrPos,
                            new Vec3(pkt.x, pkt.y, pkt.z));
                } else if (pkt.shipId != 0L) {
                    com.yourname.radaraddon.wingman.WingmanOps.chaseLockedShip(sl, player, pkt.fcrPos, pkt.shipId);
                }
                return;
            }
            if (!AirborneFcrBlockEntity.isGpsOperator(player, pkt.fcrPos)) return;
            BlockEntity be = sl.getBlockEntity(pkt.fcrPos);
            if (!(be instanceof AirborneFcrBlockEntity fcr)) return;
            if (pkt.clear) {
                fcr.clearGps();
                return;
            }
            if (pkt.hasPoint) {
                fcr.setGpsPoint(new Vec3(pkt.x, pkt.y, pkt.z), 0L);
            } else if (pkt.shipId != 0L) {
                fcr.setGpsPoint(null, pkt.shipId);
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
