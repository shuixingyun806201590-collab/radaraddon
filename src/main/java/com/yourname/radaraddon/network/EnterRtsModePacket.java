package com.yourname.radaraddon.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 进入RTS模式包（服务端→客户端）
 */
public class EnterRtsModePacket {

    public final double x, y, z;
    public final float yaw;

    public EnterRtsModePacket(double x, double y, double z, float yaw) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.yaw = yaw;
    }

    public static void encode(EnterRtsModePacket pkt, FriendlyByteBuf buf) {
        buf.writeDouble(pkt.x);
        buf.writeDouble(pkt.y);
        buf.writeDouble(pkt.z);
        buf.writeFloat(pkt.yaw);
    }

    public static EnterRtsModePacket decode(FriendlyByteBuf buf) {
        return new EnterRtsModePacket(
                buf.readDouble(), buf.readDouble(), buf.readDouble(),
                buf.readFloat()
        );
    }

    public static void handle(EnterRtsModePacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("enterRtsMode", EnterRtsModePacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
