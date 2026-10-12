package com.yourname.radaraddon.network;

import com.yourname.radaraddon.shipyard.RecycleBinSnapshot;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class RecycleBinOpenPacket {
    public final RecycleBinSnapshot snapshot;

    public RecycleBinOpenPacket(RecycleBinSnapshot snapshot) {
        this.snapshot = snapshot;
    }

    public static void encode(RecycleBinOpenPacket pkt, FriendlyByteBuf buf) {
        pkt.snapshot.write(buf);
    }

    public static RecycleBinOpenPacket decode(FriendlyByteBuf buf) {
        return new RecycleBinOpenPacket(RecycleBinSnapshot.read(buf));
    }

    public static void handle(RecycleBinOpenPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> ClientGuiDispatch.call("recycleBinOpen", RecycleBinOpenPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
