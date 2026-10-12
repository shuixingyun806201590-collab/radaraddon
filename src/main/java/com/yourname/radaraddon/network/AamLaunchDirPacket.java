package com.yourname.radaraddon.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 服务端 → 追踪客户端：同步空空弹出膛轴（PersistentData 不同步） */
public class AamLaunchDirPacket {
    public final int entityId;
    public final double dx;
    public final double dy;
    public final double dz;

    public AamLaunchDirPacket(int entityId, double dx, double dy, double dz) {
        this.entityId = entityId;
        this.dx = dx;
        this.dy = dy;
        this.dz = dz;
    }

    public static void encode(AamLaunchDirPacket msg, FriendlyByteBuf buf) {
        buf.writeVarInt(msg.entityId);
        buf.writeDouble(msg.dx);
        buf.writeDouble(msg.dy);
        buf.writeDouble(msg.dz);
    }

    public static AamLaunchDirPacket decode(FriendlyByteBuf buf) {
        return new AamLaunchDirPacket(buf.readVarInt(), buf.readDouble(), buf.readDouble(), buf.readDouble());
    }

    public static void handle(AamLaunchDirPacket msg, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("aamLaunchDir", AamLaunchDirPacket.class, msg));
        ctx.get().setPacketHandled(true);
    }
}
