package com.yourname.radaraddon.network;

import com.yourname.radaraddon.shipyard.ShipYardSnapshot;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class ShipYardSyncPacket {
    public final ShipYardSnapshot snapshot;

    public ShipYardSyncPacket(ShipYardSnapshot snapshot) {
        this.snapshot = snapshot;
    }

    public static void encode(ShipYardSyncPacket pkt, FriendlyByteBuf buf) {
        pkt.snapshot.write(buf);
    }

    public static ShipYardSyncPacket decode(FriendlyByteBuf buf) {
        return new ShipYardSyncPacket(ShipYardSnapshot.read(buf));
    }

    public static void handle(ShipYardSyncPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> ClientGuiDispatch.call("shipYardSync", ShipYardSyncPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
