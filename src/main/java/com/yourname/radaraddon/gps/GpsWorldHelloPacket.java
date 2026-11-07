package com.yourname.radaraddon.gps;

import com.yourname.radaraddon.network.SafeClientDispatch;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;
import java.util.UUID;
import java.util.function.Supplier;

/** Stable world identity announced once by the server, independent of the address used to join. */
public record GpsWorldHelloPacket(UUID worldId) {
    public static void encode(GpsWorldHelloPacket packet, FriendlyByteBuf out) {
        out.writeUUID(packet.worldId());
    }

    public static GpsWorldHelloPacket decode(FriendlyByteBuf in) {
        if (in.readableBytes() != 16) throw new IllegalArgumentException("Invalid GPS world identity length");
        return new GpsWorldHelloPacket(in.readUUID());
    }

    public static void handle(GpsWorldHelloPacket packet, Supplier<NetworkEvent.Context> context) {
        var ctx = context.get();
        var delivery = new GpsWorldDelivery(ctx.getNetworkManager(), packet.worldId());
        ctx.enqueueWork(() -> SafeClientDispatch.run("com.yourname.radaraddon.client.worldmap.GpsClientWorldKey",
                "accept", GpsWorldDelivery.class, delivery));
        ctx.setPacketHandled(true);
    }
}
