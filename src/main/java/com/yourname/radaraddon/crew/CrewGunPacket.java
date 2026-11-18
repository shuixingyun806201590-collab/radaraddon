package com.yourname.radaraddon.crew;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * CREW-P3: the gun sight's intent (C2S, {@link CrewNetwork} id 1), sent every client tick while the sight is open and once with
 * {@code view = false} when it closes. Intent only (TK-018 #14): line of sight, press counters; the server checks the rest
 * ({@link CrewGun#onIntent}). The flags byte: bit 0 = sight open, bit 1 = manual traverse (CREW-P3S, protocol 3). Top-level.
 */
public final class CrewGunPacket {
    static final int F_VIEW = 1, F_MANUAL = 2, F_LASE = 4, F_DUMP = 8, F_LAST_RETURN = 16;

    final int seq;
    final boolean view, manual;
    /** SCOPE-M1 (card 3.5, protocol 4): bit 2 lase press, bit 3 lead dump press, bit 4 last return. */
    final boolean lase, dump, lastReturn;
    final float yaw, pitch;
    final short fireSeq, ammoSeq;

    public CrewGunPacket(int seq, boolean view, float yaw, float pitch, short fireSeq, short ammoSeq) {
        this(seq, view, yaw, pitch, fireSeq, ammoSeq, false);
    }

    public CrewGunPacket(int seq, boolean view, float yaw, float pitch, short fireSeq, short ammoSeq, boolean manual) {
        this(seq, view, yaw, pitch, fireSeq, ammoSeq, manual, false, false, false);
    }

    public CrewGunPacket(int seq, boolean view, float yaw, float pitch, short fireSeq, short ammoSeq, boolean manual,
                         boolean lase, boolean dump, boolean lastReturn) {
        this.lase = lase;
        this.dump = dump;
        this.lastReturn = lastReturn;
        this.seq = seq;
        this.view = view;
        this.yaw = yaw;
        this.pitch = pitch;
        this.fireSeq = fireSeq;
        this.ammoSeq = ammoSeq;
        this.manual = manual;
    }

    public static void encode(CrewGunPacket p, FriendlyByteBuf b) {
        b.writeInt(p.seq);
        b.writeByte((p.view ? F_VIEW : 0) | (p.manual ? F_MANUAL : 0) | (p.lase ? F_LASE : 0) | (p.dump ? F_DUMP : 0)
                | (p.lastReturn ? F_LAST_RETURN : 0));
        b.writeFloat(p.yaw);
        b.writeFloat(p.pitch);
        b.writeShort(p.fireSeq);
        b.writeShort(p.ammoSeq);
    }

    public static CrewGunPacket decode(FriendlyByteBuf b) {
        int seq = b.readInt();
        int flags = b.readByte();
        float yaw = b.readFloat(), pitch = b.readFloat();
        short f = b.readShort(), a = b.readShort();
        return new CrewGunPacket(seq, (flags & F_VIEW) != 0, yaw, pitch, f, a, (flags & F_MANUAL) != 0, (flags & F_LASE) != 0,
                (flags & F_DUMP) != 0, (flags & F_LAST_RETURN) != 0);
    }

    public static void handle(CrewGunPacket p, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context c = ctx.get();
        ServerPlayer sender = c.getSender();
        c.enqueueWork(() -> {
            if (sender != null) CrewGun.onIntent(sender, new CrewGunIntent(p.view, p.yaw, p.pitch, p.fireSeq, p.ammoSeq, p.seq, p.manual,
                    p.lase, p.dump, p.lastReturn));
        });
        c.setPacketHandled(true);
    }
}
