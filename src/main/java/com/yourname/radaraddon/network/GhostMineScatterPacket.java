package com.yourname.radaraddon.network;

import com.yourname.radaraddon.minefield.GhostMineServer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 长按挂架调抛洒高度。C2S。 */
public final class GhostMineScatterPacket {
    public final BlockPos pos;
    public final int delta;

    public GhostMineScatterPacket(BlockPos pos, int delta) {
        this.pos = pos;
        this.delta = delta;
    }

    public static void encode(GhostMineScatterPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.pos);
        buf.writeByte(pkt.delta);
    }

    public static GhostMineScatterPacket decode(FriendlyByteBuf buf) {
        return new GhostMineScatterPacket(buf.readBlockPos(), buf.readByte());
    }

    public static void handle(GhostMineScatterPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer p = ctx.get().getSender();
            if (p == null || pkt == null || pkt.pos == null) return;
            if (!NetworkGuards.isFiniteVec(pkt.pos.getX(), pkt.pos.getY(), pkt.pos.getZ())) return;
            if (!NetworkGuards.requireNearBlock(p, pkt.pos, 12.0)) return;
            int d = pkt.delta >= 0 ? 4 : -4;
            GhostMineServer.adjustAgl(p, pkt.pos, d);
        });
        ctx.get().setPacketHandled(true);
    }
}
