package com.yourname.radaraddon.network;

import com.yourname.radaraddon.radar.AntennaBindOps;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

public class AntennaBindPacket {
    public static final byte UNBIND = 0;
    public static final byte SHARE = 1;
    public static final byte EXCL = 2;

    public final BlockPos console;
    public final BlockPos dish;
    public final byte mode;

    public AntennaBindPacket(BlockPos console, BlockPos dish, byte mode) {
        this.console = console;
        this.dish = dish;
        this.mode = mode;
    }

    public static void encode(AntennaBindPacket pkt, FriendlyByteBuf buf) {
        buf.writeBlockPos(pkt.console);
        buf.writeBoolean(pkt.dish != null);
        if (pkt.dish != null) buf.writeBlockPos(pkt.dish);
        buf.writeByte(pkt.mode);
    }

    public static AntennaBindPacket decode(FriendlyByteBuf buf) {
        BlockPos console = buf.readBlockPos();
        BlockPos dish = buf.readBoolean() ? buf.readBlockPos() : null;
        return new AntennaBindPacket(console, dish, buf.readByte());
    }

    public static void handle(AntennaBindPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            var sender = ctx.get().getSender();
            if (sender == null) return;
            if (!NetworkGuards.requireNearBlock(sender, pkt.console, NetworkGuards.SENSOR_WATCH_RANGE)) return;
            AntennaBindOps.Mode mode = switch (pkt.mode) {
                case SHARE -> AntennaBindOps.Mode.SHARE;
                case EXCL -> AntennaBindOps.Mode.EXCL;
                default -> AntennaBindOps.Mode.UNBIND;
            };
            AntennaBindOps.apply(sender, pkt.console, pkt.dish, mode);
        });
        ctx.get().setPacketHandled(true);
    }
}
