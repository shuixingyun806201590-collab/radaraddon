package com.yourname.radaraddon.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * 坐标指示器 RTS 镜头位置（客户端→服务端）。
 * 只记镜头坐标，绝不传送玩家（玩家身体留在原船，防卸船/抽搐）。
 */
public class DesignatorRtsCameraMovePacket {

    public final double x, y, z;
    public final float yaw, pitch;

    public DesignatorRtsCameraMovePacket(double x, double y, double z, float yaw, float pitch) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.yaw = yaw;
        this.pitch = pitch;
    }

    public static void encode(DesignatorRtsCameraMovePacket pkt, FriendlyByteBuf buf) {
        buf.writeDouble(pkt.x);
        buf.writeDouble(pkt.y);
        buf.writeDouble(pkt.z);
        buf.writeFloat(pkt.yaw);
        buf.writeFloat(pkt.pitch);
    }

    public static DesignatorRtsCameraMovePacket decode(FriendlyByteBuf buf) {
        return new DesignatorRtsCameraMovePacket(
                buf.readDouble(), buf.readDouble(), buf.readDouble(),
                buf.readFloat(), buf.readFloat()
        );
    }

    public static void handle(DesignatorRtsCameraMovePacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            var player = ctx.get().getSender();
            if (player == null) return;
            if (!NetworkGuards.inDesignatorRts(player)) return;
            if (!NetworkGuards.isFiniteVec(pkt.x, pkt.y, pkt.z)
                    || !NetworkGuards.isFinite(pkt.yaw)
                    || !NetworkGuards.isFinite(pkt.pitch)) {
                return;
            }
            player.getPersistentData().putDouble("rts_cam_x", pkt.x);
            player.getPersistentData().putDouble("rts_cam_y", pkt.y);
            player.getPersistentData().putDouble("rts_cam_z", pkt.z);
            // 故意不 setPos / teleport；也不用本包开启 RTS 会话
        });
        ctx.get().setPacketHandled(true);
    }
}
