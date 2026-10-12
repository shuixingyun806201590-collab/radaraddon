package com.yourname.radaraddon.network;

import com.yourname.radaraddon.airborne.AirbornePgBoard;
import com.yourname.radaraddon.block.entity.AirborneFcrBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 武器官精确制导任务操作。 */
public class AirborneMissionActionPacket {
    public final BlockPos fcrPos;
    public final byte op;
    public final byte missionId;
    public final boolean hasRack;
    public final BlockPos rack;
    public final boolean hasPoint;
    public final double x, y, z;
    public final long shipId;

    public AirborneMissionActionPacket(BlockPos fcrPos, byte op, byte missionId,
                                       boolean hasRack, BlockPos rack,
                                       boolean hasPoint, double x, double y, double z, long shipId) {
        this.fcrPos = fcrPos;
        this.op = op;
        this.missionId = missionId;
        this.hasRack = hasRack;
        this.rack = rack != null ? rack : BlockPos.ZERO;
        this.hasPoint = hasPoint;
        this.x = x;
        this.y = y;
        this.z = z;
        this.shipId = shipId;
    }

    public static AirborneMissionActionPacket op(BlockPos fcr, byte op, byte missionId) {
        return new AirborneMissionActionPacket(fcr, op, missionId, false, BlockPos.ZERO, false, 0, 0, 0, 0L);
    }

    public static AirborneMissionActionPacket bind(BlockPos fcr, byte missionId, BlockPos rack) {
        return new AirborneMissionActionPacket(fcr, AirbornePgBoard.BIND_PYLON, missionId,
                rack != null, rack != null ? rack : BlockPos.ZERO, false, 0, 0, 0, 0L);
    }

    public static AirborneMissionActionPacket point(BlockPos fcr, byte missionId, BlockPos rack, Vec3 p) {
        return new AirborneMissionActionPacket(fcr, AirbornePgBoard.ADD_POINT, missionId,
                rack != null, rack != null ? rack : BlockPos.ZERO, true, p.x, p.y, p.z, 0L);
    }

    public static AirborneMissionActionPacket ship(BlockPos fcr, byte missionId, BlockPos rack, long shipId) {
        return new AirborneMissionActionPacket(fcr, AirbornePgBoard.ADD_SHIP, missionId,
                rack != null, rack != null ? rack : BlockPos.ZERO, false, 0, 0, 0, shipId);
    }

    public static AirborneMissionActionPacket emitter(BlockPos fcr, byte missionId, BlockPos rack, Vec3 p, long shipId) {
        return new AirborneMissionActionPacket(fcr, AirbornePgBoard.ADD_EMITTER, missionId,
                rack != null, rack != null ? rack : BlockPos.ZERO, true, p.x, p.y, p.z, shipId);
    }

    public static void encode(AirborneMissionActionPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.fcrPos);
        buf.writeByte(p.op);
        buf.writeByte(p.missionId);
        buf.writeBoolean(p.hasRack);
        if (p.hasRack) buf.writeBlockPos(p.rack);
        buf.writeBoolean(p.hasPoint);
        if (p.hasPoint) {
            buf.writeDouble(p.x);
            buf.writeDouble(p.y);
            buf.writeDouble(p.z);
        }
        buf.writeLong(p.shipId);
    }

    public static AirborneMissionActionPacket decode(FriendlyByteBuf buf) {
        BlockPos fcr = buf.readBlockPos();
        byte op = buf.readByte();
        byte mid = buf.readByte();
        boolean hr = buf.readBoolean();
        BlockPos rack = hr ? buf.readBlockPos() : BlockPos.ZERO;
        boolean hp = buf.readBoolean();
        double x = 0, y = 0, z = 0;
        if (hp) {
            x = buf.readDouble();
            y = buf.readDouble();
            z = buf.readDouble();
        }
        long sid = buf.readLong();
        return new AirborneMissionActionPacket(fcr, op, mid, hr, rack, hp, x, y, z, sid);
    }

    public static void handle(AirborneMissionActionPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player == null || !(player.level() instanceof ServerLevel sl)) return;
            if (!NetworkGuards.requireNearBlock(player, pkt.fcrPos, NetworkGuards.DEFAULT_BLOCK_RANGE)) return;
            if (!AirborneFcrBlockEntity.isGpsOperator(player, pkt.fcrPos)) return;
            BlockEntity be = sl.getBlockEntity(pkt.fcrPos);
            if (!(be instanceof AirborneFcrBlockEntity fcr)) return;
            Vec3 point = pkt.hasPoint ? new Vec3(pkt.x, pkt.y, pkt.z) : Vec3.ZERO;
            fcr.pgBoard().handle(sl, fcr, player, pkt.op, pkt.missionId,
                    pkt.hasRack ? pkt.rack : null, pkt.hasPoint, point, pkt.shipId);
        });
        ctx.get().setPacketHandled(true);
    }
}
