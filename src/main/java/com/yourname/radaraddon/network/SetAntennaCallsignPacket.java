package com.yourname.radaraddon.network;

import com.yourname.radaraddon.radar.AntennaBindOps;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class SetAntennaCallsignPacket {
    public final BlockPos console;
    public final BlockPos dish;
    public final String callsign;

    public SetAntennaCallsignPacket(BlockPos console, BlockPos dish, String callsign) {
        this.console = console;
        this.dish = dish;
        this.callsign = callsign == null ? "" : callsign;
    }

    public static void encode(SetAntennaCallsignPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.console);
        buf.writeBlockPos(pkt.dish);
        buf.writeUtf(pkt.callsign, 8);
    }

    public static SetAntennaCallsignPacket decode(FriendlyByteBuf buf) {
        return new SetAntennaCallsignPacket(buf.readBlockPos(), buf.readBlockPos(), buf.readUtf(8));
    }

    public static void handle(SetAntennaCallsignPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            var sender = ctx.get().getSender();
            if (sender == null) return;
            if (!NetworkGuards.requireNearBlock(sender, pkt.console, NetworkGuards.SENSOR_WATCH_RANGE)) return;
            AntennaBindOps.setCallsign(sender, pkt.console, pkt.dish, pkt.callsign);
        });
        ctx.get().setPacketHandled(true);
    }
}
