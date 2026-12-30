package com.yourname.radaraddon.cannon;

import com.yourname.radaraddon.cannon.seat.SeatCannonNetwork;
import com.yourname.radaraddon.network.SafeClientDispatch;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.network.NetworkEvent;

/** One launch per gun and firing tick. All positions and velocities are in the world frame. */
public record CannonTracePacket(ResourceLocation dimension, AircraftCannonProfile gun, List<Trace> traces, long firedAt) {
    /** Zero starts a shot. A reflected leg gets only the server's remaining flight time. */
    public record Trace(int id, Vec3 muzzle, Vec3 velocity, CannonAmmo ammo, boolean tracer, int remainingTicks) {
        public Trace(int id, Vec3 muzzle, Vec3 velocity, CannonAmmo ammo, boolean tracer) {
            this(id,muzzle,velocity,ammo,tracer,0);
        }

        public Trace {
            if (remainingTicks<0 || remainingTicks>CannonFlight.FAR_TICKS)
                throw new IllegalArgumentException("Invalid trace lifetime");
        }
    }

    public CannonTracePacket(ResourceLocation dimension, AircraftCannonProfile gun, List<Trace> traces) {
        this(dimension,gun,traces,Long.MIN_VALUE);
    }

    public CannonTracePacket {
        checkSize(gun, traces.size());
        traces = List.copyOf(traces);
    }

    private static void checkSize(AircraftCannonProfile gun, int count) {
        if (count < 1 || count > gun.volley) throw new IllegalArgumentException("Invalid cannon volley size");
    }

    private static void writeVector(FriendlyByteBuf out, Vec3 v) {
        out.writeDouble(v.x).writeDouble(v.y).writeDouble(v.z);
    }

    private static Vec3 readVector(FriendlyByteBuf in) {
        Vec3 v = new Vec3(in.readDouble(), in.readDouble(), in.readDouble());
        if (!Double.isFinite(v.lengthSqr())) throw new IllegalArgumentException("Non-finite cannon trace");
        return v;
    }

    public static void encode(CannonTracePacket packet, FriendlyByteBuf out) {
        out.writeResourceLocation(packet.dimension);
        out.writeEnum(packet.gun);
        out.writeVarLong(packet.firedAt);
        out.writeByte(packet.traces.size());
        for (Trace trace : packet.traces) {
            out.writeInt(trace.id);
            writeVector(out, trace.muzzle);
            writeVector(out, trace.velocity);
            out.writeByte(trace.ammo.code);
            out.writeBoolean(trace.tracer);
            out.writeVarInt(trace.remainingTicks);
        }
    }

    public static CannonTracePacket decode(FriendlyByteBuf in) {
        ResourceLocation dimension = in.readResourceLocation();
        AircraftCannonProfile gun = in.readEnum(AircraftCannonProfile.class);
        long firedAt=in.readVarLong();
        int count = in.readUnsignedByte();
        checkSize(gun, count);
        List<Trace> traces = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            int id = in.readInt();
            Vec3 muzzle = readVector(in), velocity = readVector(in);
            int code = in.readUnsignedByte();
            CannonAmmo ammo = CannonAmmo.decode(code);
            if (code != ammo.code || !gun.accepts(ammo)) throw new IllegalArgumentException("Invalid cannon payload");
            traces.add(new Trace(id, muzzle, velocity, ammo, in.readBoolean(), in.readVarInt()));
        }
        return new CannonTracePacket(dimension, gun, traces, firedAt);
    }

    public static void handle(CannonTracePacket packet, Supplier<NetworkEvent.Context> supplier) {
        var context = supplier.get();
        context.enqueueWork(() -> SafeClientDispatch.run("com.yourname.radaraddon.cannon.client.CannonTraces",
                "receive", CannonTracePacket.class, packet));
        context.setPacketHandled(true);
    }

    public void broadcast(ServerLevel server) {
        if (!dimension.equals(server.dimension().location()) || !VsPhysics.isLiveLevel(server)) return;
        for (var player : server.players()) {
            if (player.connection == null || player instanceof FakePlayer) continue;
            Vec3 eye = VsPhysics.viewerPosition(player);
            // Include distant observers of the full flight corridor.
            for (Trace trace : traces) {
                Vec3 v = trace.velocity;
                int ticks = trace.remainingTicks>0 ? trace.remainingTicks : CannonFlight.farTicks(gun);
                double t = Math.max(0, Math.min(ticks,
                        eye.subtract(trace.muzzle).dot(v) / Math.max(1e-9, v.lengthSqr())));
                if (eye.distanceToSqr(trace.muzzle.add(v.scale(t))) <= CannonHitPacket.FX_RANGE * CannonHitPacket.FX_RANGE) {
                    SeatCannonNetwork.traces(player, this);
                    break;
                }
            }
        }
    }
}
