package com.yourname.radaraddon.network;

import com.yourname.radaraddon.arena.ArenaSnapshot;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class ArenaSyncPacket {
    public final ArenaSnapshot snapshot;

    public ArenaSyncPacket(ArenaSnapshot snapshot) {
        this.snapshot = snapshot;
    }

    public static void encode(ArenaSyncPacket pkt, FriendlyByteBuf buf) {
        pkt.snapshot.write(buf);
    }

    public static ArenaSyncPacket decode(FriendlyByteBuf buf) {
        return new ArenaSyncPacket(ArenaSnapshot.read(buf));
    }

    public static void handle(ArenaSyncPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> ClientGuiDispatch.call("arenaSync", ArenaSyncPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
