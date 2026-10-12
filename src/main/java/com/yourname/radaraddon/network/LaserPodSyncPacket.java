package com.yourname.radaraddon.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 服务端 → 客户端：瞄准/锁定/照射状态 */
public class LaserPodSyncPacket {
    public final BlockPos pos;
    public final float yaw, pitch, zoom;
    public final long lockedShipId;
    public final boolean lasing;
    public final double aimX, aimY, aimZ, range;

    public LaserPodSyncPacket(BlockPos pos, float yaw, float pitch, float zoom,
                              long lockedShipId, boolean lasing,
                              double aimX, double aimY, double aimZ, double range) {
        this.pos = pos;
        this.yaw = yaw;
        this.pitch = pitch;
        this.zoom = zoom;
        this.lockedShipId = lockedShipId;
        this.lasing = lasing;
        this.aimX = aimX;
        this.aimY = aimY;
        this.aimZ = aimZ;
        this.range = range;
    }

    public static void encode(LaserPodSyncPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.pos);
        buf.writeFloat(p.yaw);
        buf.writeFloat(p.pitch);
        buf.writeFloat(p.zoom);
        buf.writeLong(p.lockedShipId);
        buf.writeBoolean(p.lasing);
        buf.writeDouble(p.aimX);
        buf.writeDouble(p.aimY);
        buf.writeDouble(p.aimZ);
        buf.writeDouble(p.range);
    }

    public static LaserPodSyncPacket decode(FriendlyByteBuf buf) {
        return new LaserPodSyncPacket(buf.readBlockPos(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
                buf.readLong(), buf.readBoolean(),
                buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble());
    }

    public static void handle(LaserPodSyncPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("laserPodSync", LaserPodSyncPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
