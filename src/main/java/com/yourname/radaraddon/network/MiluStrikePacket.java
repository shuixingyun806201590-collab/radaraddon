package com.yourname.radaraddon.network;

import com.yourname.radaraddon.radionet.MiluStrikeOps;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 对讲机订米露任务（xyz 可忽略）。协议 319 追加 scatter；开火走 MiluStrikeFirePacket。禁止内部 record。
 */
public final class MiluStrikePacket {

    public final BlockPos radio;
    public final byte kind;
    public final byte ammo;
    public final byte volleys;
    public final byte scatter;
    public final boolean grief;
    public final double x;
    public final double y;
    public final double z;

    public MiluStrikePacket(BlockPos radio, byte kind, byte ammo, byte volleys, byte scatter, boolean grief,
                            double x, double y, double z) {
        this.radio = radio == null ? BlockPos.ZERO : radio.immutable();
        this.kind = kind;
        this.ammo = ammo;
        this.volleys = volleys;
        this.scatter = scatter;
        this.grief = grief;
        this.x = x;
        this.y = y;
        this.z = z;
    }

    public static void encode(MiluStrikePacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.radio);
        buf.writeByte(p.kind);
        buf.writeByte(p.ammo);
        buf.writeByte(p.volleys);
        buf.writeByte(p.scatter);
        buf.writeBoolean(p.grief);
        buf.writeDouble(p.x);
        buf.writeDouble(p.y);
        buf.writeDouble(p.z);
    }

    public static MiluStrikePacket decode(FriendlyByteBuf buf) {
        return new MiluStrikePacket(buf.readBlockPos(), buf.readByte(), buf.readByte(), buf.readByte(),
                buf.readByte(), buf.readBoolean(), buf.readDouble(), buf.readDouble(), buf.readDouble());
    }

    public static void handle(MiluStrikePacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer sender = ctx.get().getSender();
            if (sender == null) return;
            String msg = MiluStrikeOps.call(sender, p);
            if (msg != null && !msg.isEmpty()) {
                sender.displayClientMessage(net.minecraft.network.chat.Component.literal(msg), true);
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
