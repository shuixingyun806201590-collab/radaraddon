package com.yourname.radaraddon.network;

import com.yourname.radaraddon.radar.AntennaBindOps;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 按碟呼号远程绑定（≤10km）。列表点选仍走 {@link AntennaBindPacket}（≤96m）。 */
public class AntennaCallsignBindPacket {
    public final BlockPos console;
    public final String callsign;
    public final byte mode;

    public AntennaCallsignBindPacket(BlockPos console, String callsign, byte mode) {
        this.console = console;
        this.callsign = callsign == null ? "" : callsign;
        this.mode = mode;
    }

    public static void encode(AntennaCallsignBindPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.console);
        buf.writeUtf(pkt.callsign, 8);
        buf.writeByte(pkt.mode);
    }

    public static AntennaCallsignBindPacket decode(FriendlyByteBuf buf) {
        return new AntennaCallsignBindPacket(buf.readBlockPos(), buf.readUtf(8), buf.readByte());
    }

    public static void handle(AntennaCallsignBindPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            var sender = ctx.get().getSender();
            if (sender == null) return;
            if (!NetworkGuards.requireNearBlock(sender, pkt.console, NetworkGuards.SENSOR_WATCH_RANGE)) return;
            AntennaBindOps.Mode mode = pkt.mode == AntennaBindPacket.EXCL
                    ? AntennaBindOps.Mode.EXCL
                    : AntennaBindOps.Mode.SHARE;
            AntennaBindOps.applyByCallsign(sender, pkt.console, pkt.callsign, mode);
        });
        ctx.get().setPacketHandled(true);
    }
}
