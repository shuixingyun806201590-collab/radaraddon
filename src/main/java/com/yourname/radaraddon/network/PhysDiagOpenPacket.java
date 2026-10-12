package com.yourname.radaraddon.network;

import com.yourname.radaraddon.ops.OpsDiag;
import com.yourname.radaraddon.vs2.PhysicsTelemetrySnap;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** S2C：打开物理诊断界面并带首包数据 */
public class PhysDiagOpenPacket {

    private static final String CLIENT_HOOKS = "com.yourname.radaraddon.client.PhysDiagClientHooks";

    public final PhysicsTelemetrySnap snapshot;
    public final OpsDiag ops;
    public final boolean radarDiag;

    public PhysDiagOpenPacket(PhysicsTelemetrySnap snapshot) {
        this(snapshot, OpsDiag.EMPTY);
    }

    public PhysDiagOpenPacket(PhysicsTelemetrySnap snapshot, OpsDiag ops) {
        this(snapshot, ops, com.yourname.radaraddon.diag.RadarDiagGate.on());
    }

    public PhysDiagOpenPacket(PhysicsTelemetrySnap snapshot, OpsDiag ops, boolean radarDiag) {
        this.snapshot = snapshot;
        this.ops = ops == null ? OpsDiag.EMPTY : ops;
        this.radarDiag = radarDiag;
    }

    public static void encode(PhysDiagOpenPacket pkt, FriendlyByteBuf buf) {
        try {
            pkt.snapshot.write(buf);
            pkt.ops.write(buf);
            buf.writeBoolean(pkt.radarDiag);
        } catch (Throwable t) {
            PhysDiagSyncPacket.emptySnapshot().write(buf);
            OpsDiag.EMPTY.write(buf);
            buf.writeBoolean(false);
        }
    }

    public static PhysDiagOpenPacket decode(FriendlyByteBuf buf) {
        try {
            PhysicsTelemetrySnap snap = PhysicsTelemetrySnap.read(buf);
            OpsDiag ops = buf.isReadable() ? OpsDiag.read(buf) : OpsDiag.EMPTY;
            boolean radarDiag = buf.isReadable() && buf.readBoolean();
            return new PhysDiagOpenPacket(snap, ops, radarDiag);
        } catch (Throwable t) {
            return new PhysDiagOpenPacket(PhysDiagSyncPacket.emptySnapshot(), OpsDiag.EMPTY, false);
        }
    }

    public static void handle(PhysDiagOpenPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            if (FMLEnvironment.dist != Dist.CLIENT) return;
            try {
                Class.forName(CLIENT_HOOKS)
                        .getMethod("open", PhysDiagOpenPacket.class)
                        .invoke(null, pkt);
            } catch (Throwable ignored) {}
        });
        ctx.get().setPacketHandled(true);
    }
}
