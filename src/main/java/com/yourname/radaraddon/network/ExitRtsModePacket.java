package com.yourname.radaraddon.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 退出RTS模式包（客户端→服务端）
 *
 * 携带返回位置，服务端执行teleport确保玩家回到正确位置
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

            // 清除RTS标记
            player.getPersistentData().putBoolean("rts_mode", false);

            // 服务端强制传送玩家到返回位置（关键修复）
            // 这覆盖掉之前RtsCameraMovePacket同步的天空位置
            player.teleportTo(pkt.returnX, pkt.returnY, pkt.returnZ);
            player.setYRot(pkt.returnYaw);
            player.setXRot(pkt.returnPitch);
        });
        ctx.get().setPacketHandled(true);
    }
}
