package com.yourname.radaraddon.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * RTS摄像机位置同步包（客户端→服务端）
 *
 * 放置路径: src/main/java/com/yourname/radaraddon/network/RtsCameraMovePacket.java
 */
public class RtsCameraMovePacket {

    public final double x, y, z;
    public final float yaw, pitch;

    public RtsCameraMovePacket(double x, double y, double z, float yaw, float pitch) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.yaw = yaw;
        this.pitch = pitch;
    }

    public static void encode(RtsCameraMovePacket pkt, FriendlyByteBuf buf) {
        buf.writeDouble(pkt.x);
        buf.writeDouble(pkt.y);
        buf.writeDouble(pkt.z);
        buf.writeFloat(pkt.yaw);
        buf.writeFloat(pkt.pitch);
    }

    public static RtsCameraMovePacket decode(FriendlyByteBuf buf) {
        return new RtsCameraMovePacket(
                buf.readDouble(), buf.readDouble(), buf.readDouble(),
                buf.readFloat(), buf.readFloat()
        );
    }

    public static void handle(RtsCameraMovePacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            var player = ctx.get().getSender();
            if (player == null) return;
            // 服务端：设置RTS标记 + 记录摄像机位置
            player.getPersistentData().putBoolean("rts_mode", true);
            player.getPersistentData().putDouble("rts_cam_x", pkt.x);
            player.getPersistentData().putDouble("rts_cam_y", pkt.y);
            player.getPersistentData().putDouble("rts_cam_z", pkt.z);
            // 同步玩家位置到摄像机（这样服务端知道玩家在哪里）
            player.setPos(pkt.x, pkt.y - player.getEyeHeight(), pkt.z);
        });
        ctx.get().setPacketHandled(true);
    }
}
