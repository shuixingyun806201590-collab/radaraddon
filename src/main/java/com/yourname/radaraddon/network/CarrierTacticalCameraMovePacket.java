package com.yourname.radaraddon.network;

import com.yourname.radaraddon.carrier.CarrierRtsSupport;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * C2S：航母战术俯视心跳。
 * 只缓存相机坐标 + 强制加载指挥台区块。
 * 禁止 teleport 玩家——会与客户端假相机对拉导致视角抽搐，船上还会把人甩出船体。
 */
public class CarrierTacticalCameraMovePacket {

    public final double x, y, z;
    public final float yaw, pitch;

    public CarrierTacticalCameraMovePacket(double x, double y, double z, float yaw, float pitch) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.yaw = yaw;
        this.pitch = pitch;
    }

    public static void encode(CarrierTacticalCameraMovePacket pkt, FriendlyByteBuf buf) {
        buf.writeDouble(pkt.x);
        buf.writeDouble(pkt.y);
        buf.writeDouble(pkt.z);
        buf.writeFloat(pkt.yaw);
        buf.writeFloat(pkt.pitch);
    }

    public static CarrierTacticalCameraMovePacket decode(FriendlyByteBuf buf) {
        return new CarrierTacticalCameraMovePacket(
                buf.readDouble(), buf.readDouble(), buf.readDouble(),
                buf.readFloat(), buf.readFloat());
    }

    public static void handle(CarrierTacticalCameraMovePacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player == null) return;
            if (!player.getPersistentData().getBoolean("carrier_rts_mode")) return;
            if (!Double.isFinite(pkt.x) || !Double.isFinite(pkt.y) || !Double.isFinite(pkt.z)) return;
            player.getPersistentData().putDouble("carrier_rts_cam_x", pkt.x);
            player.getPersistentData().putDouble("carrier_rts_cam_y", pkt.y);
            player.getPersistentData().putDouble("carrier_rts_cam_z", pkt.z);
            if (player.getPersistentData().contains("carrier_rts_block")
                    && player.level() instanceof ServerLevel sl) {
                BlockPos pos = BlockPos.of(player.getPersistentData().getLong("carrier_rts_block"));
                CarrierRtsSupport.forceCarrierChunks(sl, pos, true);
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
