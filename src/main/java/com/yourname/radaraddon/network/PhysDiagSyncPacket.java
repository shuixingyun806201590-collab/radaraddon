package com.yourname.radaraddon.network;

import com.yourname.radaraddon.ops.OpsDiag;
import com.yourname.radaraddon.vs2.PhysicsTelemetrySeverity;
import com.yourname.radaraddon.vs2.PhysicsTelemetrySnap;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.NetworkEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.List;
import java.util.function.Supplier;

/** S2C：刷新诊断数据 */
public class PhysDiagSyncPacket {

    private static final Logger LOGGER = LogManager.getLogger();
    private static final String CLIENT_HOOKS = "com.yourname.radaraddon.client.PhysDiagClientHooks";

    public final PhysicsTelemetrySnap snapshot;
    public final OpsDiag ops;
    public final boolean radarDiag;

    public PhysDiagSyncPacket(PhysicsTelemetrySnap snapshot) {
        this(snapshot, OpsDiag.EMPTY);
    }

    public PhysDiagSyncPacket(PhysicsTelemetrySnap snapshot, OpsDiag ops) {
        this(snapshot, ops, com.yourname.radaraddon.diag.RadarDiagGate.on());
    }

    public PhysDiagSyncPacket(PhysicsTelemetrySnap snapshot, OpsDiag ops, boolean radarDiag) {
        this.snapshot = snapshot;
        this.ops = ops == null ? OpsDiag.EMPTY : ops;
        this.radarDiag = radarDiag;
    }

    public static void encode(PhysDiagSyncPacket pkt, FriendlyByteBuf buf) {
        try {
            pkt.snapshot.write(buf);
            pkt.ops.write(buf);
            buf.writeBoolean(pkt.radarDiag);
        } catch (Throwable t) {
            LOGGER.error("[RadarAddon] PhysDiagSync encode failed", t);
            emptySnapshot().write(buf);
            OpsDiag.EMPTY.write(buf);
            buf.writeBoolean(false);
        }
    }

    public static PhysDiagSyncPacket decode(FriendlyByteBuf buf) {
        try {
            PhysicsTelemetrySnap snap = PhysicsTelemetrySnap.read(buf);
            OpsDiag ops = buf.isReadable() ? OpsDiag.read(buf) : OpsDiag.EMPTY;
            boolean radarDiag = buf.isReadable() && buf.readBoolean();
            return new PhysDiagSyncPacket(snap, ops, radarDiag);
        } catch (Throwable t) {
            LOGGER.error("[RadarAddon] PhysDiagSync decode failed", t);
            return new PhysDiagSyncPacket(emptySnapshot(), OpsDiag.EMPTY, false);
        }
    }

    static PhysicsTelemetrySnap emptySnapshot() {
        return new PhysicsTelemetrySnap(
                0, 0, 0, false, 0, PhysicsTelemetrySeverity.OK, "",
                List.of(), List.of(), List.of(), List.of(),
                0, 0, false, -1, -1, false, 0, -1, false, "OK", 1.0, 0,
                "IDLE", 0L, -1, -1, "",
                0, 0, 0, 0, -1, 0, 0, 0, "",
                0, "", "",
                false, "关闭", false,
                false, false, false, false, false, false, false, false);
    }

    public static void handle(PhysDiagSyncPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            if (FMLEnvironment.dist != Dist.CLIENT) return;
            try {
                Class.forName(CLIENT_HOOKS)
                        .getMethod("sync", PhysDiagSyncPacket.class)
                        .invoke(null, pkt);
            } catch (Throwable ignored) {}
        });
        ctx.get().setPacketHandled(true);
    }
}
