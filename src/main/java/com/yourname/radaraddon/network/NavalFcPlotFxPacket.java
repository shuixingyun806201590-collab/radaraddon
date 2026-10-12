package com.yourname.radaraddon.network;

import com.yourname.radaraddon.navalfc.NavalFcPlotArc;
import com.yourname.radaraddon.navalfc.NavalFcPlotLaser;
import com.yourname.radaraddon.navalfc.NavalFcPlotShell;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * 射击计算机 PPI 附加层：解算弹道 + 在飞炮弹。末尾追加包；形状变了要 bump 协议。
 */
public final class NavalFcPlotFxPacket {
    public static final int MAX_ARCS = 4;
    public static final int MAX_SHELLS = 24;
    public static final int MAX_LASERS = 8;

    public final long shipId;
    public final float headingDeg;
    public final List<NavalFcPlotArc> arcs;
    public final List<NavalFcPlotShell> shells;
    public final List<NavalFcPlotLaser> lasers;

    public NavalFcPlotFxPacket(long shipId, float headingDeg,
                                List<NavalFcPlotArc> arcs, List<NavalFcPlotShell> shells) {
        this(shipId, headingDeg, arcs, shells, List.of());
    }

    public NavalFcPlotFxPacket(long shipId, float headingDeg,
                                List<NavalFcPlotArc> arcs, List<NavalFcPlotShell> shells,
                                List<NavalFcPlotLaser> lasers) {
        this.shipId = shipId;
        this.headingDeg = headingDeg;
        this.arcs = arcs != null ? arcs : List.of();
        this.shells = shells != null ? shells : List.of();
        this.lasers = lasers != null ? lasers : List.of();
    }

    public static void encode(NavalFcPlotFxPacket p, FriendlyByteBuf buf) {
        buf.writeLong(p.shipId);
        buf.writeFloat(p.headingDeg);
        int na = Math.min(MAX_ARCS, p.arcs.size());
        buf.writeByte(na);
        for (int i = 0; i < na; i++) p.arcs.get(i).encode(buf);
        int ns = Math.min(MAX_SHELLS, p.shells.size());
        buf.writeByte(ns);
        for (int i = 0; i < ns; i++) p.shells.get(i).encode(buf);
        int nl = Math.min(MAX_LASERS, p.lasers.size());
        buf.writeByte(nl);
        for (int i = 0; i < nl; i++) p.lasers.get(i).encode(buf);
    }

    public static NavalFcPlotFxPacket decode(FriendlyByteBuf buf) {
        long sid = buf.readLong();
        float hdg = buf.readFloat();
        int na = Math.min(MAX_ARCS, buf.readUnsignedByte());
        List<NavalFcPlotArc> arcs = new ArrayList<>(na);
        for (int i = 0; i < na; i++) arcs.add(NavalFcPlotArc.decode(buf));
        int ns = Math.min(MAX_SHELLS, buf.readUnsignedByte());
        List<NavalFcPlotShell> shells = new ArrayList<>(ns);
        for (int i = 0; i < ns; i++) shells.add(NavalFcPlotShell.decode(buf));
        int nl = buf.readableBytes() > 0 ? Math.min(MAX_LASERS, buf.readUnsignedByte()) : 0;
        List<NavalFcPlotLaser> lasers = new ArrayList<>(nl);
        for (int i = 0; i < nl; i++) lasers.add(NavalFcPlotLaser.decode(buf));
        return new NavalFcPlotFxPacket(sid, hdg, arcs, shells, lasers);
    }

    public static void handle(NavalFcPlotFxPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> SafeClientDispatch.run("navalFcPlotFx", NavalFcPlotFxPacket.class, pkt));
        ctx.get().setPacketHandled(true);
    }
}
