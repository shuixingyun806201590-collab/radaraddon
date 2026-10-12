package com.yourname.radaraddon.network;

import com.yourname.radaraddon.shipyard.ShipYardSnapshot;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class ShipYardOpenPacket {
    public final ShipYardSnapshot snapshot;

    public ShipYardOpenPacket(ShipYardSnapshot snapshot) {
        this.snapshot = snapshot;
    }

    public static void encode(ShipYardOpenPacket pkt, FriendlyByteBuf buf) {
        pkt.snapshot.write(buf);
    }

    public static ShipYardOpenPacket decode(FriendlyByteBuf buf) {
        return new ShipYardOpenPacket(ShipYardSnapshot.read(buf));
    }

    public static void handle(ShipYardOpenPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> ClientGuiDispatch.call("shipYardOpen", ShipYardOpenPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
