package com.yourname.radaraddon.network;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** 机载 ESM：正在扫描的辐射源（GPS 雷达图）。 */
public class AirborneEsmPlotPacket {

    public static final int MAX = 24;

    public final BlockPos fcrPos;
    public final boolean hasEsm;
    public final List<AirborneEsmPlotSnap> plots;

    public AirborneEsmPlotPacket(BlockPos fcrPos, boolean hasEsm, List<AirborneEsmPlotSnap> plots) {
        this.fcrPos = fcrPos;
        this.hasEsm = hasEsm;
        this.plots = plots != null ? plots : List.of();
    }

    public static void encode(AirborneEsmPlotPacket p, FriendlyByteBuf buf) {
        buf.writeBlockPos(p.fcrPos);
        buf.writeBoolean(p.hasEsm);
        int n = Math.min(MAX, p.plots.size());
        buf.writeByte(n);
        for (int i = 0; i < n; i++) {
            AirborneEsmPlotSnap pl = p.plots.get(i);
            buf.writeFloat((float) pl.x());
            buf.writeFloat((float) pl.y());
            buf.writeFloat((float) pl.z());
            buf.writeFloat(pl.radius());
            buf.writeByte(pl.kind());
            buf.writeLong(pl.shipId());
        }
    }

    public static AirborneEsmPlotPacket decode(FriendlyByteBuf buf) {
        BlockPos fcr = buf.readBlockPos();
        boolean has = buf.readBoolean();
        int n = buf.readUnsignedByte();
        List<AirborneEsmPlotSnap> list = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            list.add(new AirborneEsmPlotSnap(buf.readFloat(), buf.readFloat(), buf.readFloat(),
                    buf.readFloat(), buf.readByte(), buf.readLong()));
        }
        return new AirborneEsmPlotPacket(fcr, has, list);
    }

    public static void handle(AirborneEsmPlotPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("airborneEsmPlots", AirborneEsmPlotPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
