package com.yourname.radaraddon.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class EnterLaserPodPacket {
    public final BlockPos pos;
    public final int faceX, faceZ;
    public final float zoom, yaw, pitch;
    public final long lockedShipId;
    public final boolean lasing;
    public final int wingmanEntityId;
    public final BlockPos localPod;

    public EnterLaserPodPacket(BlockPos pos, int faceX, int faceZ, float zoom, float yaw, float pitch,
                               long lockedShipId, boolean lasing) {
        this(pos, faceX, faceZ, zoom, yaw, pitch, lockedShipId, lasing, 0, BlockPos.ZERO);
    }

    public EnterLaserPodPacket(BlockPos pos, int faceX, int faceZ, float zoom, float yaw, float pitch,
                               long lockedShipId, boolean lasing, int wingmanEntityId, BlockPos localPod) {
        this.pos = pos;
        this.faceX = faceX;
        this.faceZ = faceZ;
        this.zoom = zoom;
        this.yaw = yaw;
        this.pitch = pitch;
        this.lockedShipId = lockedShipId;
        this.lasing = lasing;
        this.wingmanEntityId = wingmanEntityId;
        this.localPod = localPod == null ? BlockPos.ZERO : localPod.immutable();
    }

    public static void encode(EnterLaserPodPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.pos);
        buf.writeVarInt(p.faceX);
        buf.writeVarInt(p.faceZ);
        buf.writeFloat(p.zoom);
        buf.writeFloat(p.yaw);
        buf.writeFloat(p.pitch);
        buf.writeLong(p.lockedShipId);
        buf.writeBoolean(p.lasing);
        buf.writeVarInt(p.wingmanEntityId);
        buf.writeBlockPos(p.localPod);
    }

    public static EnterLaserPodPacket decode(FriendlyByteBuf buf) {
        return new EnterLaserPodPacket(buf.readBlockPos(), buf.readVarInt(), buf.readVarInt(),
                buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readLong(), buf.readBoolean(),
                buf.readVarInt(), buf.readBlockPos());
    }

    public static void handle(EnterLaserPodPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("enterLaserPod", EnterLaserPodPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
