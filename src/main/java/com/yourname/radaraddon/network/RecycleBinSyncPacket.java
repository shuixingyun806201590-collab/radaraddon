package com.yourname.radaraddon.network;

import com.yourname.radaraddon.shipyard.RecycleBinSnapshot;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class RecycleBinSyncPacket {
    public final RecycleBinSnapshot snapshot;

    public RecycleBinSyncPacket(RecycleBinSnapshot snapshot) {
        this.snapshot = snapshot;
    }

    public static void encode(RecycleBinSyncPacket pkt, FriendlyByteBuf buf) {
        pkt.snapshot.write(buf);
    }

    public static RecycleBinSyncPacket decode(FriendlyByteBuf buf) {
        return new RecycleBinSyncPacket(RecycleBinSnapshot.read(buf));
    }

    public static void handle(RecycleBinSyncPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> ClientGuiDispatch.call("recycleBinSync", RecycleBinSyncPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
