package com.yourname.radaraddon.network;

import com.yourname.radaraddon.airborne.AirborneSketchBoard;
import com.yourname.radaraddon.block.entity.AirborneFcrBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 武器官在 GPS 图上画示意（直线 / 箭头 / 圆 / 叉）。 */
public class AirborneSketchActionPacket {
    public final BlockPos fcrPos;
    public final byte op;
    public final byte type;
    public final byte color;
    public final float x0, z0, x1, z1;

    public AirborneSketchActionPacket(BlockPos fcrPos, byte op, byte type, byte color,
                                      float x0, float z0, float x1, float z1) {
        this.fcrPos = fcrPos;
        this.op = op;
        this.type = type;
        this.color = color;
        this.x0 = x0;
        this.z0 = z0;
        this.x1 = x1;
        this.z1 = z1;
    }

    public static AirborneSketchActionPacket add(BlockPos fcr, AirborneSketchBoard.Mark m) {
        return new AirborneSketchActionPacket(fcr, AirborneSketchBoard.OP_ADD,
                m.type(), m.color(), m.x0(), m.z0(), m.x1(), m.z1());
    }

    public static AirborneSketchActionPacket undo(BlockPos fcr) {
        return new AirborneSketchActionPacket(fcr, AirborneSketchBoard.OP_UNDO, (byte) 0, (byte) 0, 0, 0, 0, 0);
    }

    public static AirborneSketchActionPacket clear(BlockPos fcr) {
        return new AirborneSketchActionPacket(fcr, AirborneSketchBoard.OP_CLEAR, (byte) 0, (byte) 0, 0, 0, 0, 0);
    }

    public static void encode(AirborneSketchActionPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.fcrPos);
        buf.writeByte(p.op);
        if (p.op == AirborneSketchBoard.OP_ADD) {
            buf.writeByte(p.type);
            buf.writeByte(p.color);
            buf.writeFloat(p.x0);
            buf.writeFloat(p.z0);
            buf.writeFloat(p.x1);
            buf.writeFloat(p.z1);
        }
    }

    public static AirborneSketchActionPacket decode(FriendlyByteBuf buf) {
        BlockPos fcr = buf.readBlockPos();
        byte op = buf.readByte();
        if (op != AirborneSketchBoard.OP_ADD) {
            return new AirborneSketchActionPacket(fcr, op, (byte) 0, (byte) 0, 0, 0, 0, 0);
        }
        return new AirborneSketchActionPacket(fcr, op, buf.readByte(), buf.readByte(),
                buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat());
    }

    public static void handle(AirborneSketchActionPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player == null || !(player.level() instanceof ServerLevel sl)) return;
            if (!NetworkGuards.requireNearBlock(player, pkt.fcrPos, NetworkGuards.DEFAULT_BLOCK_RANGE)) return;
            if (!AirborneFcrBlockEntity.isGpsOperator(player, pkt.fcrPos)) return;
            BlockEntity be = sl.getBlockEntity(pkt.fcrPos);
            if (!(be instanceof AirborneFcrBlockEntity fcr)) return;
            fcr.handleSketch(pkt);
        });
        ctx.get().setPacketHandled(true);
    }
}
