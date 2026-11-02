package com.yourname.radaraddon.bombsight.net;

import com.yourname.radaraddon.bombsight.NordenSightBlockEntity;
import com.yourname.radaraddon.network.NetworkGuards;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * C2S (bombsight protocol 1): the operator's synced aim. Target point (world, the ground under the cross), the sight's own
 * synchronous ground velocity and climb (blocks/tick, NordenSync), the fit residual (blocks) and flags. Sent every 2 ticks while
 * synced; flags 0 = sync dropped. Top-level class.
 */
public final class NordenAimPacket {
    public static final int SYNCED = 1, HARDCORE = 2, SYNC_SOLVED = 4;
    public final BlockPos sight;
    public final double tx, ty, tz;
    public final float gvx, gvz, climb, residual;
    public final int flags;

    public NordenAimPacket(BlockPos sight, double tx, double ty, double tz, float gvx, float gvz, float climb, float residual, int flags) {
        this.sight = sight; this.tx = tx; this.ty = ty; this.tz = tz; this.gvx = gvx; this.gvz = gvz; this.climb = climb;
        this.residual = residual; this.flags = flags;
    }

    public static void encode(NordenAimPacket p, FriendlyByteBuf b) {
        b.writeBlockPos(p.sight);
        b.writeDouble(p.tx); b.writeDouble(p.ty); b.writeDouble(p.tz);
        b.writeFloat(p.gvx); b.writeFloat(p.gvz); b.writeFloat(p.climb); b.writeFloat(p.residual);
        b.writeByte(p.flags);
    }

    public static NordenAimPacket decode(FriendlyByteBuf b) {
        return new NordenAimPacket(b.readBlockPos(), b.readDouble(), b.readDouble(), b.readDouble(), b.readFloat(), b.readFloat(),
                b.readFloat(), b.readFloat(), b.readUnsignedByte());
    }

    public static void handle(NordenAimPacket p, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer sp = ctx.get().getSender();
            if (sp == null || p.sight == null) return;
            if (!(ExistingBlockEntities.get(sp.serverLevel(), p.sight) instanceof NordenSightBlockEntity be)) return;
            if (!NetworkGuards.requireNearBlock(sp, p.sight, NordenSightBlockEntity.OPERATOR_RANGE)) return;
            if (!Double.isFinite(p.tx + p.ty + p.tz) || !Float.isFinite(p.gvx + p.gvz + p.climb)) return;
            be.onAim(sp, p);
        });
        ctx.get().setPacketHandled(true);
    }
}
