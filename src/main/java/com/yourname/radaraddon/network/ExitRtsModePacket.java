package com.yourname.radaraddon.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 退出RTS模式包（客户端→服务端）
 *
 * 携带返回位置（仅保留线格式；服务端按进入时记下的返回点 teleport）
 *
 * 放置路径: src/main/java/com/yourname/radaraddon/network/ExitRtsModePacket.java
 */
public class ExitRtsModePacket {

    public final double returnX, returnY, returnZ;
    public final float returnYaw, returnPitch;

    public ExitRtsModePacket(double returnX, double returnY, double returnZ,
                              float returnYaw, float returnPitch) {
        this.returnX = returnX;
        this.returnY = returnY;
        this.returnZ = returnZ;
        this.returnYaw = returnYaw;
        this.returnPitch = returnPitch;
    }

    public static void encode(ExitRtsModePacket pkt, FriendlyByteBuf buf) {
        buf.writeDouble(pkt.returnX);
        buf.writeDouble(pkt.returnY);
        buf.writeDouble(pkt.returnZ);
        buf.writeFloat(pkt.returnYaw);
        buf.writeFloat(pkt.returnPitch);
    }

    public static ExitRtsModePacket decode(FriendlyByteBuf buf) {
        return new ExitRtsModePacket(
                buf.readDouble(), buf.readDouble(), buf.readDouble(),
                buf.readFloat(), buf.readFloat()
        );
    }

    public static void handle(ExitRtsModePacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            var player = ctx.get().getSender();
            if (player == null) return;

            // 忽略客户端传来的返回坐标：只在 RTS 会话中，按进入时服务端记下的点传送
            AirStrikeRtsSession.end(player);
        });
        ctx.get().setPacketHandled(true);
    }
}
