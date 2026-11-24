package com.yourname.radaraddon.crew;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * CREW-DES-1 (card 3): the commander designates a point for the gun (C2S, {@link CrewNetwork} id 6, protocol 6): a sequence
 * number, the world point (the client's ray along the commander's line, own vehicle ignored; its far end when nothing is hit)
 * and {@code cancel} (drop the designation). The server checks the seat, the gun and the range ({@link CrewGun#onDesignate}).
 * Top-level.
 */
public final class CrewDesignatePacket {
    public final int seq;
    public final double x, y, z;
    public final boolean cancel;

    public CrewDesignatePacket(int seq, double x, double y, double z, boolean cancel) {
        this.seq = seq;
        this.x = x;
        this.y = y;
        this.z = z;
        this.cancel = cancel;
    }

    public static void encode(CrewDesignatePacket p, FriendlyByteBuf b) {
        b.writeVarInt(p.seq);
        b.writeDouble(p.x);
        b.writeDouble(p.y);
        b.writeDouble(p.z);
        b.writeBoolean(p.cancel);
    }

    public static CrewDesignatePacket decode(FriendlyByteBuf b) {
        return new CrewDesignatePacket(b.readVarInt(), b.readDouble(), b.readDouble(), b.readDouble(), b.readBoolean());
    }

    public static void handle(CrewDesignatePacket p, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context c = ctx.get();
        ServerPlayer sender = c.getSender();
        c.enqueueWork(() -> {
            if (sender != null) CrewGun.onDesignate(sender, p);
        });
        c.setPacketHandled(true);
    }
}
