package com.yourname.radaraddon.crew;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * SCOPE-M1 (card 3.3, 3.7.1 #4): the M1 sight's rangefinder result for a seated player (S2C, {@link CrewNetwork} id 5): the
 * range read (m; the stored range when not a press's answer), the stored range (CREW review M1), status ({@link CrewLaser} OK / INVALID / FAR), more than one return, the fire control lays with a lead now,
 * and whether this is a press's answer ({@code fresh}; false = the stored state resent when a sight opens or the range was set
 * by hand). The client side is reached only through {@link DistExecutor} (no client class on a dedicated server). Top-level.
 */
public final class CrewLaseResultPacket {
    public final long shipId;
    public final short range;
    /** CREW review M1: the server's stored range (what the gun lays for; the base of X + wheel). */
    public final short stored;
    public final byte status;
    public final boolean multi, leadOn, fresh;

    public CrewLaseResultPacket(long shipId, int range, int status, boolean multi, boolean leadOn, boolean fresh, int stored) {
        this.stored = (short) Math.max(0, Math.min(Short.MAX_VALUE, stored));
        this.shipId = shipId;
        this.range = (short) Math.max(0, Math.min(Short.MAX_VALUE, range));
        this.status = (byte) status;
        this.multi = multi;
        this.leadOn = leadOn;
        this.fresh = fresh;
    }

    public static void encode(CrewLaseResultPacket p, FriendlyByteBuf b) {
        b.writeLong(p.shipId);
        b.writeShort(p.range);
        b.writeShort(p.stored);
        b.writeByte(p.status);
        b.writeByte((p.multi ? 1 : 0) | (p.leadOn ? 2 : 0) | (p.fresh ? 4 : 0));
    }

    public static CrewLaseResultPacket decode(FriendlyByteBuf b) {
        long ship = b.readLong();
        int range = b.readShort(), stored = b.readShort(), status = b.readByte(), f = b.readByte();
        return new CrewLaseResultPacket(ship, range, status, (f & 1) != 0, (f & 2) != 0, (f & 4) != 0, stored);
    }

    public static void handle(CrewLaseResultPacket p, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context c = ctx.get();
        c.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.yourname.radaraddon.crew.client.CrewGunView.onLase(p)));
        c.setPacketHandled(true);
    }
}
