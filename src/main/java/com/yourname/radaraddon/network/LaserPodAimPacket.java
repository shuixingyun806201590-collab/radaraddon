package com.yourname.radaraddon.network;

import com.yourname.radaraddon.block.entity.LaserTargetingPodBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 客户端 → 服务端：瞄准角 / 变焦 */
public class LaserPodAimPacket {
    public final BlockPos pos;
    public final float yaw, pitch, zoom;

    public LaserPodAimPacket(BlockPos pos, float yaw, float pitch, float zoom) {
        this.pos = pos;
        this.yaw = yaw;
        this.pitch = pitch;
        this.zoom = zoom;
    }

    public static void encode(LaserPodAimPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.pos);
        buf.writeFloat(p.yaw);
        buf.writeFloat(p.pitch);
        buf.writeFloat(p.zoom);
    }

    public static LaserPodAimPacket decode(FriendlyByteBuf buf) {
        return new LaserPodAimPacket(buf.readBlockPos(), buf.readFloat(), buf.readFloat(), buf.readFloat());
    }

    public static void handle(LaserPodAimPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context c = ctx.get();
        c.enqueueWork(() -> {
            ServerPlayer player = c.getSender();
            if (player == null) return;
            LaserTargetingPodBlockEntity pod = com.yourname.radaraddon.wingman.WingmanLaserBridge.require(player, pkt.pos);
            if (pod != null && !pod.eo().hasSession() && !(pod instanceof com.yourname.radaraddon.eo.EoWingmanDevice)) {
                pod.setLook(pkt.yaw, pkt.pitch);
                pod.setZoom(pkt.zoom);
            }
        });
        c.setPacketHandled(true);
    }
}
