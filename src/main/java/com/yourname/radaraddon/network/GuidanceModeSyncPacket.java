package com.yourname.radaraddon.network;

import com.yourname.radaraddon.GuidanceMode;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class GuidanceModeSyncPacket {
    public final BlockPos pos;
    public final String mode;
    public final boolean isTracking;

    public GuidanceModeSyncPacket(BlockPos pos, String mode, boolean isTracking) {
        this.pos = pos; this.mode = mode; this.isTracking = isTracking;
    }

    public static void encode(GuidanceModeSyncPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.pos);
        buf.writeUtf(pkt.mode, 16);
        buf.writeBoolean(pkt.isTracking);
    }

    public static GuidanceModeSyncPacket decode(FriendlyByteBuf buf) {
        return new GuidanceModeSyncPacket(buf.readBlockPos(), buf.readUtf(16), buf.readBoolean());
    }

    public static void handle(GuidanceModeSyncPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("guidanceModeSync", GuidanceModeSyncPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}