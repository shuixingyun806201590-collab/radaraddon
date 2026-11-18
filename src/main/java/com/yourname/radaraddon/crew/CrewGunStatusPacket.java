package com.yourname.radaraddon.crew;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * CREW-P3: the gun's state for a player seated on the vehicle (S2C, {@link CrewNetwork} id 2), every 5 ticks: state
 * ({@link CrewGunRules} GUN..IDLE), laid / loaded / next-HE flags, rounds aboard, the sight in ship-local coordinates (the
 * client carries it with the ship's render transform) and why it would not fire now. The client side is reached only
 * through {@link DistExecutor} (no client class on a dedicated server). Top-level.
 */
public final class CrewGunStatusPacket {
    public final long shipId;
    public final byte state, flags, reason;
    public final short ap, he, carts;
    public final float sx, sy, sz;

    public static final int F_LAID = 1, F_LOADED = 2, F_HE = 4, F_SIGHT = 8;

    public CrewGunStatusPacket(long shipId, byte state, byte flags, short ap, short he, short carts, float sx, float sy, float sz, byte reason) {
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
    }

    public static CrewGunStatusPacket decode(FriendlyByteBuf b) {
        return new CrewGunStatusPacket(b.readLong(), b.readByte(), b.readByte(), b.readShort(), b.readShort(), b.readShort(),
                b.readFloat(), b.readFloat(), b.readFloat(), b.readByte());
    }

    public static void handle(CrewGunStatusPacket p, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context c = ctx.get();
        c.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.yourname.radaraddon.crew.client.CrewGunView.onStatus(p)));
        c.setPacketHandled(true);
    }
}
