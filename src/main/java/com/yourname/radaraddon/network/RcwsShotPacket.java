package com.yourname.radaraddon.network;

import java.util.function.Supplier;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkEvent;

/** S2C: a round left the muzzle. Client draws a tracer; it does not decide hits. */
public final class RcwsShotPacket {
    public final int roundId;
    public final byte weapon;
    public final Vec3 origin;
    public final float dx;
    public final float dy;
    public final float dz;
    public final long serverTick;

    public RcwsShotPacket(int roundId, byte weapon, Vec3 origin, float dx, float dy, float dz, long serverTick) {
        this.roundId = roundId;
        this.weapon = weapon;
        this.origin = origin == null ? Vec3.ZERO : origin;
        this.dx = dx;
        this.dy = dy;
        this.dz = dz;
        this.serverTick = serverTick;
    }

    public static void encode(RcwsShotPacket p, FriendlyByteBuf buf) {
        buf.writeVarInt(p.roundId);
        buf.writeByte(p.weapon);
        buf.writeDouble(p.origin.x);
        buf.writeDouble(p.origin.y);
        buf.writeDouble(p.origin.z);
        buf.writeFloat(p.dx);
        buf.writeFloat(p.dy);
        buf.writeFloat(p.dz);
        buf.writeLong(p.serverTick);
    }

    public static RcwsShotPacket decode(FriendlyByteBuf buf) {
        return new RcwsShotPacket(buf.readVarInt(), buf.readByte(),
                new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()),
                buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readLong());
    }

    public static void handle(RcwsShotPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run(
                "com.yourname.radaraddon.client.rcws.RcwsTracerRenderer", "onShot", RcwsShotPacket.class, p));
        ctx.get().setPacketHandled(true);
    }
}
