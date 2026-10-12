package com.yourname.radaraddon.network;

import com.yourname.radaraddon.radionet.MiluStrikeOps;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 米露挂起任务开火 / 取消。末尾新包，协议 320。禁止内部 record。
 */
public final class MiluStrikeFirePacket {

    public static final byte FIRE = 0;
    public static final byte CANCEL = 1;

    public final BlockPos radio;
    public final byte op;
    public final double x;
    public final double y;
    public final double z;

    public MiluStrikeFirePacket(BlockPos radio, byte op, double x, double y, double z) {
        this.radio = radio == null ? BlockPos.ZERO : radio.immutable();
        this.op = op;
        this.x = x;
        this.y = y;
        this.z = z;
    }

    public static MiluStrikeFirePacket fire(BlockPos radio, double x, double y, double z) {
        return new MiluStrikeFirePacket(radio, FIRE, x, y, z);
    }

    public static MiluStrikeFirePacket cancel(BlockPos radio) {
        return new MiluStrikeFirePacket(radio, CANCEL, 0, 0, 0);
    }

    public static void encode(MiluStrikeFirePacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.radio);
        buf.writeByte(p.op);
        buf.writeDouble(p.x);
        buf.writeDouble(p.y);
        buf.writeDouble(p.z);
    }

    public static MiluStrikeFirePacket decode(FriendlyByteBuf buf) {
        return new MiluStrikeFirePacket(buf.readBlockPos(), buf.readByte(),
                buf.readDouble(), buf.readDouble(), buf.readDouble());
    }

    public static void handle(MiluStrikeFirePacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer sender = ctx.get().getSender();
            if (sender == null) return;
            String msg = p.op == CANCEL
                    ? MiluStrikeOps.cancel(sender)
                    : MiluStrikeOps.fireAt(sender, p.x, p.y, p.z);
            if (msg != null && !msg.isEmpty()) {
                sender.displayClientMessage(net.minecraft.network.chat.Component.literal(msg), true);
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
