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
            if (!NetworkGuards.isFiniteVec(pkt.x, pkt.y, pkt.z)
                    || !NetworkGuards.isFinite(pkt.yaw)
                    || !NetworkGuards.isFinite(pkt.pitch)) {
                return;
            }
            // 会话只能由服务端 Shift+右键空袭控制器发放的许可开启（见 AirStrikeRtsSession）
            if (!AirStrikeRtsSession.acceptCamera(player)) return;
            double[] cam = AirStrikeRtsSession.clampCamera(player, pkt.x, pkt.y, pkt.z);
            // 服务端：记录摄像机位置
            player.getPersistentData().putDouble("rts_cam_x", cam[0]);
            player.getPersistentData().putDouble("rts_cam_y", cam[1]);
            player.getPersistentData().putDouble("rts_cam_z", cam[2]);
            // 同步玩家位置到摄像机（这样服务端知道玩家在哪里）
            player.setPos(cam[0], cam[1] - player.getEyeHeight(), cam[2]);
        });
        ctx.get().setPacketHandled(true);
    }
}
