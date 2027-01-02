package com.yourname.radaraddon.cannon;

import com.yourname.radaraddon.cannon.seat.SeatCannonNetwork;
import com.yourname.radaraddon.network.SafeClientDispatch;
import com.yourname.radaraddon.vs2.ShipAnchorCodec;
import com.yourname.radaraddon.vs2.ShipAnchorPoint;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

/** One client effect per firing tick, independent of the number of shells in the volley. */
public record CannonFxPacket(AircraftCannonProfile gun, boolean airburst, ShipAnchorPoint muzzle,
                             Vec3 forward, Vec3 right, Vec3 velocity, long sourceShip, int fired, int firstBore) {
    public CannonFxPacket {
        if (airburst ? fired != 0 || firstBore != 0 : fired < 1 || fired > gun.volley
                || firstBore < 0 || firstBore >= CannonBores.count(gun))
            throw new IllegalArgumentException("Invalid cannon volley");
    }

    public CannonFxPacket(AircraftCannonProfile gun, boolean airburst, ShipAnchorPoint muzzle,
                          Vec3 forward, Vec3 right, Vec3 velocity, long sourceShip, int fired) {
        this(gun, airburst, muzzle, forward, right, velocity, sourceShip, fired, 0);
    }

    /** One flash per rotating bank, independent of which tube fired first. */
    public Vec3 flashCenter(Vec3 resolvedMuzzle) {
        return CannonBores.count(gun) > 2
                ? resolvedMuzzle.subtract(CannonBores.offset(gun,firstBore,right,right.cross(forward).normalize().scale(right.length())))
                : resolvedMuzzle;
    }

    public Vec3 ejectionPort(Vec3 resolvedMuzzle) {
        return CannonBores.port(gun, firstBore, resolvedMuzzle, forward, right);
    }
    public CannonFxPacket(AircraftCannonProfile gun, boolean airburst, ShipAnchorPoint muzzle,
                          Vec3 forward, Vec3 right, Vec3 velocity, long sourceShip) {
        this(gun, airburst, muzzle, forward, right, velocity, sourceShip, airburst ? 0 : gun.volley);
    }

    public CannonFxPacket(AircraftCannonProfile gun, boolean airburst, ShipAnchorPoint muzzle,
                          Vec3 forward, Vec3 right, Vec3 velocity) {
        this(gun, airburst, muzzle, forward, right, velocity, muzzle.shipId);
    }

    private static void vector(FriendlyByteBuf b, Vec3 v) {
        b.writeFloat((float)v.x).writeFloat((float)v.y).writeFloat((float)v.z);
    }

    private static Vec3 vector(FriendlyByteBuf b) {
        Vec3 v = new Vec3(b.readFloat(), b.readFloat(), b.readFloat());
        if (!Double.isFinite(v.lengthSqr())) throw new IllegalArgumentException("Invalid cannon effect vector");
        return v;
    }

    public static void encode(CannonFxPacket p, FriendlyByteBuf b) {
        b.writeEnum(p.gun);
        b.writeBoolean(p.airburst);
        ShipAnchorCodec.write(b, p.muzzle);
        if (p.airburst) b.writeLong(p.sourceShip);
        else b.writeByte(p.fired | p.firstBore << 5);
        vector(b, p.forward);
        vector(b, p.right);
        vector(b, p.velocity);
    }

    public static CannonFxPacket decode(FriendlyByteBuf b) {
        var gun = b.readEnum(AircraftCannonProfile.class);
        boolean burst = b.readBoolean();
        var source = ShipAnchorCodec.read(b);
        if (!source.sane()) throw new IllegalArgumentException("Invalid cannon effect origin");
        long ship = burst ? b.readLong() : source.shipId;
        int volley = burst ? 0 : b.readUnsignedByte();
        return new CannonFxPacket(gun, burst, source, vector(b), vector(b), vector(b), ship, volley & 31, volley >>> 5);
    }

    public static void handle(CannonFxPacket packet, Supplier<NetworkEvent.Context> supplier) {
        var context = supplier.get();
        context.enqueueWork(() -> SafeClientDispatch.run("com.yourname.radaraddon.cannon.client.CannonEffects",
                "emit", CannonFxPacket.class, packet));
        context.setPacketHandled(true);
    }

    void broadcast(ServerLevel server) {
        if (!muzzle.sane()) return;
        int range = CannonHitPacket.FX_RANGE;
        for (var player : server.players()) {
            if (player.connection != null && !(player instanceof net.minecraftforge.common.util.FakePlayer)
                    && VsPhysics.viewerPosition(player).distanceToSqr(muzzle.wx, muzzle.wy, muzzle.wz) <= range * range)
                SeatCannonNetwork.effects(player, this);
        }
    }
}
