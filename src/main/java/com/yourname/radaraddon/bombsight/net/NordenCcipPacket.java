package com.yourname.radaraddon.bombsight.net;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * S2C (bombsight protocol 3, CCIP-1), every 2 ticks to a watching pilot: where a bomb from that rack lands if the fire key is
 * pressed now (NordenCcip: HUD packet release, real ground). fallTicks = ticks to impact; step = impact travel per tick of
 * release delay (blocks, the HUD's quantisation); platform = VS point velocity at the spawn (blocks/tick, world), used for the
 * first fix's rate. Top-level class.
 */
public final class NordenCcipPacket {
    /** BURST: a cluster canister; protocol 5: the point is its bomblets' pattern centre on the ground (they fall from the burst). */
    public static final int HAS_SOLUTION = 1, ESTIMATED_GROUND = 2, UNSUPPORTED = 4, BURST = 8;
    /** Protocol 4: a KG bay is bringing its next round down (fire refuses it for up to 20 ticks): the HUD says WAIT. */
    public static final int CYCLING = 16;
    public final BlockPos radar, rack;
    public final int flags;
    public final double ix, iy, iz;
    public final float fallTicks, step, px, py, pz;

    public NordenCcipPacket(BlockPos radar, BlockPos rack, int flags, double ix, double iy, double iz, float fallTicks, float step,
            float px, float py, float pz) {
        this.radar = radar; this.rack = rack; this.flags = flags; this.ix = ix; this.iy = iy; this.iz = iz;
        this.fallTicks = fallTicks; this.step = step; this.px = px; this.py = py; this.pz = pz;
    }

    public static void encode(NordenCcipPacket p, FriendlyByteBuf b) {
        b.writeBlockPos(p.radar); b.writeBlockPos(p.rack); b.writeByte(p.flags);
        b.writeDouble(p.ix); b.writeDouble(p.iy); b.writeDouble(p.iz);
        b.writeFloat(p.fallTicks); b.writeFloat(p.step); b.writeFloat(p.px); b.writeFloat(p.py); b.writeFloat(p.pz);
    }

    public static NordenCcipPacket decode(FriendlyByteBuf b) {
        return new NordenCcipPacket(b.readBlockPos(), b.readBlockPos(), b.readByte(), b.readDouble(), b.readDouble(), b.readDouble(),
                b.readFloat(), b.readFloat(), b.readFloat(), b.readFloat(), b.readFloat());
    }

    public static void handle(NordenCcipPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> com.yourname.radaraddon.client.hmd.CcipHud.onPacket(p)));
        ctx.get().setPacketHandled(true);
    }
}
