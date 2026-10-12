package com.yourname.radaraddon.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Retired with ai_sensor. Kept so protocol 269 packet ids do not shift. */
public class AISensorConfigPacket {
    public final BlockPos pos;
    public final int scanRange, scanInterval, speedMode, heightMode;
    public final boolean filterSmall, filterMedium, filterLarge;
    public final double speedThreshold, heightThreshold;

    public AISensorConfigPacket(BlockPos pos, int scanRange, int scanInterval, boolean filterSmall, boolean filterMedium, boolean filterLarge, double speedThreshold, int speedMode, double heightThreshold, int heightMode) {
        this.pos = pos; this.scanRange = scanRange; this.scanInterval = scanInterval; this.filterSmall = filterSmall; this.filterMedium = filterMedium; this.filterLarge = filterLarge;
        this.speedThreshold = speedThreshold; this.speedMode = speedMode; this.heightThreshold = heightThreshold; this.heightMode = heightMode;
    }

    public static void encode(AISensorConfigPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.pos); buf.writeInt(pkt.scanRange); buf.writeInt(pkt.scanInterval);
        buf.writeBoolean(pkt.filterSmall); buf.writeBoolean(pkt.filterMedium); buf.writeBoolean(pkt.filterLarge);
        buf.writeDouble(pkt.speedThreshold); buf.writeInt(pkt.speedMode); buf.writeDouble(pkt.heightThreshold); buf.writeInt(pkt.heightMode);
    }

    public static AISensorConfigPacket decode(FriendlyByteBuf buf) {
        return new AISensorConfigPacket(buf.readBlockPos(), buf.readInt(), buf.readInt(), buf.readBoolean(), buf.readBoolean(), buf.readBoolean(), buf.readDouble(), buf.readInt(), buf.readDouble(), buf.readInt());
    }

    public static void handle(AISensorConfigPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().setPacketHandled(true);
    }
}
