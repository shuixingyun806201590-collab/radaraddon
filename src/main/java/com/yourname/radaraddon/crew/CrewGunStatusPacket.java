package com.yourname.radaraddon.crew;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * CREW-P3: the gun's state for a player seated on the vehicle (S2C, {@link CrewNetwork} id 2), every 5 ticks: state
 * ({@link CrewGunRules} GUN..IDLE), laid / loaded / next-HE flags, rounds aboard, the sight as an offset from the receiving
 * player's seat entity's block ({@code sx, sy, sz}; card review 8.2 H4: small numbers, exact in a float - shipyard coordinates
 * would not be; the client adds its seat block and carries it with the ship's render transform) and why it would not fire now. The client side is reached only
 * through {@link DistExecutor} (no client class on a dedicated server). Top-level.
 */
public final class CrewGunStatusPacket {
    public final long shipId;
    public final byte state, flags, reason;
    public final short ap, he, carts;
    public final float sx, sy, sz;
    /** CREW-DES-1 (protocol 6): the commander's designated point (world), when {@link #designated}. */
    public final boolean designated;
    public final boolean ammoSelection;
    public final byte controls;
    public final long weaponEpoch;
    public static final int C_DIRECT=1, C_RADAR=2, C_RADAR_ON=4, C_AUTOMATIC=8, C_FIRE_MODE=16, C_AMMO_COUNT=32, C_FIRE_PENDING=64;
    /** Protocol 8 name retained for source compatibility; protocol 9 separates control and ammo display capabilities. */
    public static final int C_RACK=C_DIRECT;
    public final double dx, dy, dz;

    /**
     * SCOPE-M1 (card 3.3, review R2): F_SHOT_KNOWN / F_SHOT_HE = the shot in the breech is known / is HE (the M1 ammo letter);
     * F_LEAD = the M1 fire control lays with a lead now. Protocol 4. (The barrel mark is drawn from the client's own gun entity,
     * {@code CrewGunView.barrelWorld}: no barrel angles in here - card 6.)
     */
    public static final int F_LAID = 1, F_LOADED = 2, F_HE = 4, F_SIGHT = 8, F_SHOT_KNOWN = 16, F_SHOT_HE = 32, F_LEAD = 64, F_AMMO_LOCKED = 128;

    public CrewGunStatusPacket(long shipId, byte state, byte flags, short ap, short he, short carts, float sx, float sy, float sz, byte reason) {
        this(shipId, state, flags, ap, he, carts, sx, sy, sz, reason, false, 0, 0, 0);
    }

    public CrewGunStatusPacket(long shipId, byte state, byte flags, short ap, short he, short carts, float sx, float sy, float sz, byte reason,
                               boolean designated, double dx, double dy, double dz) {
        this(shipId, state, flags, ap, he, carts, sx, sy, sz, reason, designated, dx, dy, dz, true);
    }

    public CrewGunStatusPacket(long shipId, byte state, byte flags, short ap, short he, short carts, float sx, float sy, float sz, byte reason,
                               boolean designated, double dx, double dy, double dz, boolean ammoSelection) {
        this(shipId,state,flags,ap,he,carts,sx,sy,sz,reason,designated,dx,dy,dz,ammoSelection,(byte)0);
    }

    public CrewGunStatusPacket(long shipId, byte state, byte flags, short ap, short he, short carts, float sx, float sy, float sz, byte reason,
                               boolean designated, double dx, double dy, double dz, boolean ammoSelection, byte controls) {
        this(shipId,state,flags,ap,he,carts,sx,sy,sz,reason,designated,dx,dy,dz,ammoSelection,controls,0);
    }
    public CrewGunStatusPacket(long shipId, byte state, byte flags, short ap, short he, short carts, float sx, float sy, float sz, byte reason,
                               boolean designated, double dx, double dy, double dz, boolean ammoSelection, byte controls,long weaponEpoch) {
        this.weaponEpoch=weaponEpoch;
        this.controls=controls;
        this.ammoSelection = ammoSelection;
        this.designated = designated;
        this.dx = dx;
        this.dy = dy;
        this.dz = dz;
        this.shipId = shipId;
        this.state = state;
        this.flags = flags;
        this.ap = ap;
        this.he = he;
        this.carts = carts;
        this.sx = sx;
        this.sy = sy;
        this.sz = sz;
        this.reason = reason;
    }

    public static void encode(CrewGunStatusPacket p, FriendlyByteBuf b) {
        b.writeLong(p.shipId);
        b.writeByte(p.state);
        b.writeByte(p.flags);
        b.writeShort(p.ap);
        b.writeShort(p.he);
        b.writeShort(p.carts);
        b.writeFloat(p.sx);
        b.writeFloat(p.sy);
        b.writeFloat(p.sz);
        b.writeByte(p.reason);
        b.writeByte(p.controls);
        b.writeBoolean(p.ammoSelection);
        b.writeLong(p.weaponEpoch);
        b.writeBoolean(p.designated);
        if (p.designated) {
            b.writeDouble(p.dx);
            b.writeDouble(p.dy);
            b.writeDouble(p.dz);
        }
    }

    public static CrewGunStatusPacket decode(FriendlyByteBuf b) {
        long id = b.readLong();
        byte state = b.readByte(), flags = b.readByte();
        short ap = b.readShort(), he = b.readShort(), carts = b.readShort();
        float sx = b.readFloat(), sy = b.readFloat(), sz = b.readFloat();
        byte reason = b.readByte();
        byte controls=b.readByte();
        boolean selection = b.readBoolean();
        long epoch=b.readLong();
        boolean des = b.readBoolean();
        return des ? new CrewGunStatusPacket(id, state, flags, ap, he, carts, sx, sy, sz, reason, true, b.readDouble(), b.readDouble(), b.readDouble(), selection, controls,epoch)
                : new CrewGunStatusPacket(id, state, flags, ap, he, carts, sx, sy, sz, reason, false, 0, 0, 0, selection, controls,epoch);
    }

    public static void handle(CrewGunStatusPacket p, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context c = ctx.get();
        c.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.yourname.radaraddon.crew.client.CrewGunView.onStatus(p)));
        c.setPacketHandled(true);
    }
}
