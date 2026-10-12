package com.yourname.radaraddon.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 服务端 → 客户端：挂架朝向，供慢低头插值起点 */
public class BombHangDirPacket {
    public final int entityId;
    public final double dx;
    public final double dy;
    public final double dz;

    public BombHangDirPacket(int entityId, double dx, double dy, double dz) {
        this.entityId = entityId;
        this.dx = dx;
        this.dy = dy;
        this.dz = dz;
    }

    public static void encode(BombHangDirPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.entityId);
        buf.writeDouble(msg.dx);
        buf.writeDouble(msg.dy);
        buf.writeDouble(msg.dz);
    }

    public static BombHangDirPacket decode(FriendlyByteBuf buf) {
        return new BombHangDirPacket(buf.readVarInt(), buf.readDouble(), buf.readDouble(), buf.readDouble());
    }

    public static void handle(BombHangDirPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("bombHangDir", BombHangDirPacket.class, msg));
        ctx.get().setPacketHandled(true);
    }
}
