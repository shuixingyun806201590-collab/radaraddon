package com.yourname.radaraddon.bombsight.net;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * S2C (bombsight protocol 2), every 2 ticks to the operator: {@link com.yourname.radaraddon.bombsight.NordenSightState} status,
 * release solution (fall ticks, impact point on the ground if released now, impact travel per tick; ttg / along / cross are 0
 * since protocol 2),
 * the aircraft (VS point velocity of the sight, blocks/tick, world; heading yaw; airspeed), stores (bombs left, kind label) and
 * the operator settings echoed back. Top-level class.
 */
public final class NordenSolutionPacket {
    public final BlockPos sight;
    public final int status, bombs, stickCount, stickInterval, flags;
    public final float ttg, fallTicks, alongErr, crossErr, step, vx, vy, vz, headingYaw;
    public final double ix, iy, iz;
    public final String bombLabel;
    /** Protocol 6 (CLU-1): the sight's cluster height of burst (blocks above ground, 0 = timer) and the bomblet pattern's half width (blocks, 0 = none). */
    public final int hob;
    public final float spread;
    public static final int ARMED = 1, HARDCORE = 2, GUIDED_WARN = 4, HAS_SOLUTION = 8;
    /** Protocol 2: the impact ground lies in an unloaded column; sea level stood in. */
    public static final int ESTIMATED_GROUND = 16;
    /**
     * Protocol 4 (R13): BURST = a cluster canister opens in the air (protocol 5, R14: the point is then its bomblets' pattern centre
     * on the ground, not the burst point); BAY_CYCLING = a KG bay is bringing its next round down.
     */
    public static final int BURST = 32, BAY_CYCLING = 64;

    public NordenSolutionPacket(BlockPos sight, int status, int bombs, int stickCount, int stickInterval, int flags, float ttg,
            float fallTicks, float alongErr, float crossErr, float step, float vx, float vy, float vz, float headingYaw, double ix,
            double iy, double iz, String bombLabel, int hob, float spread) {
        this.sight = sight; this.status = status; this.bombs = bombs; this.stickCount = stickCount; this.stickInterval = stickInterval;
        this.flags = flags; this.ttg = ttg; this.fallTicks = fallTicks; this.alongErr = alongErr; this.crossErr = crossErr; this.step = step;
        this.vx = vx; this.vy = vy; this.vz = vz; this.headingYaw = headingYaw; this.ix = ix; this.iy = iy; this.iz = iz;
        this.bombLabel = bombLabel == null ? "" : bombLabel;
        this.hob = hob; this.spread = spread;
    }

    public static void encode(NordenSolutionPacket p, FriendlyByteBuf b) {
        b.writeBlockPos(p.sight);
        b.writeByte(p.status); b.writeVarInt(p.bombs); b.writeByte(p.stickCount); b.writeByte(p.stickInterval); b.writeByte(p.flags);
        b.writeFloat(p.ttg); b.writeFloat(p.fallTicks); b.writeFloat(p.alongErr); b.writeFloat(p.crossErr); b.writeFloat(p.step);
        b.writeFloat(p.vx); b.writeFloat(p.vy); b.writeFloat(p.vz); b.writeFloat(p.headingYaw);
        b.writeDouble(p.ix); b.writeDouble(p.iy); b.writeDouble(p.iz);
        b.writeUtf(p.bombLabel, 64);
        b.writeVarInt(p.hob); b.writeFloat(p.spread);
    }

    public static NordenSolutionPacket decode(FriendlyByteBuf b) {
        return new NordenSolutionPacket(b.readBlockPos(), b.readUnsignedByte(), b.readVarInt(), b.readUnsignedByte(), b.readUnsignedByte(),
                b.readUnsignedByte(), b.readFloat(), b.readFloat(), b.readFloat(), b.readFloat(), b.readFloat(), b.readFloat(), b.readFloat(),
                b.readFloat(), b.readFloat(), b.readDouble(), b.readDouble(), b.readDouble(), b.readUtf(64), b.readVarInt(), b.readFloat());
    }

    public static void handle(NordenSolutionPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> com.yourname.radaraddon.client.bombsight.NordenSightClient.onSolution(p)));
        ctx.get().setPacketHandled(true);
    }
}
