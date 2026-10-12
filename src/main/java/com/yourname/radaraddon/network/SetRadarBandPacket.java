package com.yourname.radaraddon.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class SetRadarBandPacket {
    private final BlockPos pos;
    private final String band;
    private final boolean isTracking;

    public SetRadarBandPacket(BlockPos pos, String band, boolean isTracking) {
        this.pos = pos; this.band = band; this.isTracking = isTracking;
    }

    public static void encode(SetRadarBandPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.pos);
        buf.writeUtf(pkt.band);
        buf.writeBoolean(pkt.isTracking);
    }

    public static SetRadarBandPacket decode(FriendlyByteBuf buf) {
        try {
            if (buf.readableBytes() < 8) return new SetRadarBandPacket(BlockPos.ZERO, "", false);
            BlockPos pos = buf.readBlockPos();
            if (!PacketUtf.fits(buf, 32)) return new SetRadarBandPacket(BlockPos.ZERO, "", false);
            String band = buf.readUtf();
            boolean isTracking = buf.readableBytes() >= 1 && buf.readBoolean();
            return new SetRadarBandPacket(pos, band, isTracking);
        } catch (Throwable ignored) {
            return new SetRadarBandPacket(BlockPos.ZERO, "", false);
        }
    }

    public static void handle(SetRadarBandPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            // 波段改由馈源频率决定；保留包以免挪协议号。
        });
        ctx.get().setPacketHandled(true);
    }
}