package com.yourname.radaraddon.crew;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * CREW-P3: the gun sight's intent (C2S, {@link CrewNetwork} id 1), sent every client tick while the sight is open and once with
 * {@code view = false} when it closes. Intent only (TK-018 #14): line of sight, press counters; the server checks the rest
 * ({@link CrewGun#onIntent}). Top-level.
 */
public final class CrewGunPacket {
    final int seq;
    final boolean view;
    final float yaw, pitch;
    final short fireSeq, ammoSeq;

    public CrewGunPacket(int seq, boolean view, float yaw, float pitch, short fireSeq, short ammoSeq) {
        this.seq = seq;
        this.view = view;
        this.yaw = yaw;
        this.pitch = pitch;
        this.fireSeq = fireSeq;
        this.ammoSeq = ammoSeq;
    }

    public static void encode(CrewGunPacket p, FriendlyByteBuf b) {
        b.writeInt(p.seq);
        b.writeByte(p.view ? 1 : 0);
        b.writeFloat(p.yaw);
        b.writeFloat(p.pitch);
        b.writeShort(p.fireSeq);
        b.writeShort(p.ammoSeq);
    }

    public static CrewGunPacket decode(FriendlyByteBuf b) {
        int seq = b.readInt();
        boolean view = (b.readByte() & 1) != 0;
        float yaw = b.readFloat(), pitch = b.readFloat();
        short f = b.readShort(), a = b.readShort();
        return new CrewGunPacket(seq, view, yaw, pitch, f, a);
    }

    public static void handle(CrewGunPacket p, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context c = ctx.get();
        ServerPlayer sender = c.getSender();
        c.enqueueWork(() -> {
            if (sender != null) CrewGun.onIntent(sender, new CrewGunIntent(p.view, p.yaw, p.pitch, p.fireSeq, p.ammoSeq, p.seq));
        });
        c.setPacketHandled(true);
    }
}
