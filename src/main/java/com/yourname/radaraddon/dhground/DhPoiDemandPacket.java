package com.yourname.radaraddon.dhground;

import com.yourname.radaraddon.dh.DhPoiServer;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

/** Native-DH preparation opt-in. The server chooses the player, world, position and work limits. */
public record DhPoiDemandPacket(boolean enabled, int radius, boolean roadsOnly) {
    public DhPoiDemandPacket(boolean enabled, int radius) { this(enabled, radius, false); }
    public static final int MIN_RADIUS = 512, MAX_RADIUS = 16384;

    public static void encode(DhPoiDemandPacket packet, FriendlyByteBuf buffer) {
        buffer.writeByte(DhGroundNetwork.FORMAT);
        buffer.writeBoolean(packet.enabled);
        buffer.writeInt(packet.radius);
        buffer.writeBoolean(packet.roadsOnly);
    }

    public static DhPoiDemandPacket decode(FriendlyByteBuf buffer) {
        if (buffer.readableBytes() != 7 || buffer.readUnsignedByte() != DhGroundNetwork.FORMAT) {
            buffer.skipBytes(buffer.readableBytes());
            return new DhPoiDemandPacket(false, 0);
        }
        return new DhPoiDemandPacket(buffer.readBoolean(), buffer.readInt(), buffer.readBoolean());
    }

    public static void handle(DhPoiDemandPacket packet, Supplier<NetworkEvent.Context> supplier) {
        NetworkEvent.Context context = supplier.get();
        // Invalid bytes must not renew or cancel another valid lease.
        if (packet.radius >= MIN_RADIUS && packet.radius <= MAX_RADIUS) context.enqueueWork(() -> {
            var player = context.getSender();
            if (player != null) DhPoiServer.demand(player, packet.enabled, packet.radius, packet.roadsOnly);
        });
        context.setPacketHandled(true);
    }
}
