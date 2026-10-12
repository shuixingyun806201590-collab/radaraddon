package com.yourname.radaraddon.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

public class MissileFuelerSyncPacket {
    public final BlockPos pos;
    public final int energy;
    public final int energyCap;
    public final int fluid;
    public final int fluidCap;
    public final String fluidName;
    public final List<MissileFuelerCell> cells;
    public final boolean powered;
    public final int rateMilli;
    public final int rateCapMilli;
    public final int etaTicks;
    public final int etaAllTicks;
    public final boolean walkLapped;
    public final boolean ballistic;

    public MissileFuelerSyncPacket(BlockPos pos, int energy, int energyCap, int fluid, int fluidCap,
                                   String fluidName, List<MissileFuelerCell> cells,
                                   boolean powered, int rateMilli, int rateCapMilli,
                                   int etaTicks, int etaAllTicks, boolean walkLapped, boolean ballistic) {
        this.pos = pos;
        this.energy = energy;
        this.energyCap = energyCap;
        this.fluid = fluid;
        this.fluidCap = fluidCap;
        this.fluidName = fluidName != null ? fluidName : "";
        this.cells = cells != null ? cells : List.of();
        this.powered = powered;
        this.rateMilli = rateMilli;
        this.rateCapMilli = rateCapMilli;
        this.etaTicks = etaTicks;
        this.etaAllTicks = etaAllTicks;
        this.walkLapped = walkLapped;
        this.ballistic = ballistic;
    }

    public static void encode(MissileFuelerSyncPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.pos);
        buf.writeVarInt(p.energy);
        buf.writeVarInt(p.energyCap);
        buf.writeVarInt(p.fluid);
        buf.writeVarInt(p.fluidCap);
        buf.writeUtf(p.fluidName, 64);
        buf.writeVarInt(p.cells.size());
        for (MissileFuelerCell c : p.cells) {
            buf.writeBlockPos(c.pos());
            buf.writeByte(c.kind());
            buf.writeByte(c.fuelPct());
            buf.writeByte(c.targetPct());
            buf.writeBoolean(c.filling());
        }
        buf.writeBoolean(p.powered);
        buf.writeVarInt(p.rateMilli);
        buf.writeVarInt(p.rateCapMilli);
        buf.writeVarInt(p.etaTicks);
        buf.writeVarInt(p.etaAllTicks);
        buf.writeBoolean(p.walkLapped);
        buf.writeBoolean(p.ballistic);
    }

    public static MissileFuelerSyncPacket decode(FriendlyByteBuf buf) {
        BlockPos pos = buf.readBlockPos();
        int energy = buf.readVarInt();
        int energyCap = buf.readVarInt();
        int fluid = buf.readVarInt();
        int fluidCap = buf.readVarInt();
        String name = buf.readUtf(64);
        int n = buf.readVarInt();
        List<MissileFuelerCell> cells = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            cells.add(new MissileFuelerCell(buf.readBlockPos(), buf.readByte(), buf.readByte(), buf.readByte(), buf.readBoolean()));
        }
        boolean powered = buf.readBoolean();
        int rateMilli = buf.readVarInt();
        int rateCapMilli = buf.readVarInt();
        int etaTicks = buf.readVarInt();
        int etaAllTicks = buf.readVarInt();
        boolean walkLapped = buf.readBoolean();
        boolean ballistic = buf.readBoolean();
        return new MissileFuelerSyncPacket(pos, energy, energyCap, fluid, fluidCap, name, cells,
                powered, rateMilli, rateCapMilli, etaTicks, etaAllTicks, walkLapped, ballistic);
    }

    public static void handle(MissileFuelerSyncPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("missileFuelerSync", MissileFuelerSyncPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
