package com.yourname.radaraddon.network;

import com.yourname.radaraddon.arena.ArenaSnapshot;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class ArenaOpenPacket {
    public final ArenaSnapshot snapshot;

    public ArenaOpenPacket(ArenaSnapshot snapshot) {
        this.snapshot = snapshot;
    }

    public static void encode(ArenaOpenPacket pkt, FriendlyByteBuf buf) {
        pkt.snapshot.write(buf);
    }

    public static ArenaOpenPacket decode(FriendlyByteBuf buf) {
        return new ArenaOpenPacket(ArenaSnapshot.read(buf));
    }

    public static void handle(ArenaOpenPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> ClientGuiDispatch.call("arenaOpen", ArenaOpenPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
