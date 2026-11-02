package com.yourname.radaraddon.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * RLV-5, server → client on {@code radaraddon:ext} (protocol 9): a rack AAM was cold-ejected; draw it in its aircraft's
 * drawn frame until the motor lights (see {@code RackReleaseVisual}). Top-level.
 * Fields: varint entity, long shipId, double seatX/Y/Z (shipyard), float axisX/Y/Z (shipyard rack axis),
 * byte igniteTicks — changing fields needs an ExtNetwork protocol bump.
 */
public class RackReleasePacket {
    public final int entity;
    public final long shipId;
    public final double seatX, seatY, seatZ;
    public final float axisX, axisY, axisZ;
    public final int igniteTicks;

    public RackReleasePacket(int entity, long shipId, double seatX, double seatY, double seatZ,
            float axisX, float axisY, float axisZ, int igniteTicks) {
        this.entity = entity;
        this.shipId = shipId;
        this.seatX = seatX;
        this.seatY = seatY;
        this.seatZ = seatZ;
        this.axisX = axisX;
        this.axisY = axisY;
        this.axisZ = axisZ;
        this.igniteTicks = igniteTicks;
    }

    public static void encode(RackReleasePacket p, FriendlyByteBuf buf) {
        buf.writeVarInt(p.entity);
        buf.writeLong(p.shipId);
        buf.writeDouble(p.seatX);
        buf.writeDouble(p.seatY);
        buf.writeDouble(p.seatZ);
        buf.writeFloat(p.axisX);
        buf.writeFloat(p.axisY);
        buf.writeFloat(p.axisZ);
        buf.writeByte(p.igniteTicks);
    }

    public static RackReleasePacket decode(FriendlyByteBuf buf) {
        return new RackReleasePacket(buf.readVarInt(), buf.readLong(), buf.readDouble(), buf.readDouble(),
                buf.readDouble(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readUnsignedByte());
    }

    public static void handle(RackReleasePacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("com.yourname.radaraddon.client.RackReleaseVisualClient",
                "handle", RackReleasePacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
