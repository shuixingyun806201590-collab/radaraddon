package com.yourname.radaraddon.crew;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * CREW-P3S (card 3.2): the T0 gun scope on the vehicle's gun for a seated player (S2C, {@link CrewNetwork} id 3), sent when it
 * changes and when his sight opens: reticle, max / default magnification, zero range, the mount's pitch range, the gun
 * entity's id and the side the scope hangs on (no sensitivity: client only, review L1'), plus the breech round's ballistics
 * for the mil table. {@code present = false}: no scope (the P3 sight). The client side is reached only through
 * {@link DistExecutor} (no client class on a dedicated server). Top-level.
 */
public final class CrewGunOpticsPacket {
    public final long shipId;
    public final CrewGunOptics optics;

    public CrewGunOpticsPacket(long shipId, CrewGunOptics optics) {
        this.shipId = shipId;
        this.optics = optics == null ? CrewGunOptics.NONE : optics;
    }

    public static void encode(CrewGunOpticsPacket p, FriendlyByteBuf b) {
        CrewGunOptics o = p.optics;
        b.writeLong(p.shipId);
        b.writeBoolean(o.present());
        b.writeUtf(o.reticle(), CrewGunOptics.RETICLE_MAX);
        b.writeFloat(o.magMax());
        b.writeFloat(o.magDefault());
        b.writeShort(o.rangeZero());
        b.writeInt(o.poceId());
        b.writeByte(o.side());
        b.writeFloat(o.pitchMin());
        b.writeFloat(o.pitchMax());
        b.writeFloat(o.charge());
        b.writeFloat(o.gravity());
        b.writeFloat(o.drag());
        b.writeBoolean(o.quadratic());
        b.writeByte(o.kind());                                   // SCOPE-M1, protocol 4
        b.writeByte(o.camSide());
        b.writeByte(o.camFwd());
    }

    public static CrewGunOpticsPacket decode(FriendlyByteBuf b) {
        long ship = b.readLong();
        boolean present = b.readBoolean();
        String reticle = b.readUtf(CrewGunOptics.RETICLE_MAX);
        float magMax = b.readFloat(), magDefault = b.readFloat();
        int zero = b.readShort();
        int poce = b.readInt();
        int side = b.readByte();
        float pMin = b.readFloat(), pMax = b.readFloat();
        float charge = b.readFloat(), gravity = b.readFloat(), drag = b.readFloat();
        boolean quadratic = b.readBoolean();
        int kind = b.readByte(), camSide = b.readByte(), camFwd = b.readByte();
        return new CrewGunOpticsPacket(ship, new CrewGunOptics(present, reticle, magMax, magDefault, zero, poce, side, pMin, pMax,
                charge, gravity, drag, quadratic, kind, camSide, camFwd));
    }

    public static void handle(CrewGunOpticsPacket p, Supplier<NetworkEvent.Context> ctx) {
        NetworkEvent.Context c = ctx.get();
        c.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.yourname.radaraddon.crew.client.CrewGunView.onOptics(p)));
        c.setPacketHandled(true);
    }
}
