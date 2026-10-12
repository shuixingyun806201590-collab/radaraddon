package com.yourname.radaraddon.network;

import com.yourname.radaraddon.vs2.PhysicsHistoryLog;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** S2C：6h 物理历史报告视图 */
public class PhysHistorySyncPacket {

    private static final String CLIENT_HOOKS = "com.yourname.radaraddon.client.PhysDiagClientHooks";

    public final PhysicsHistoryLog.ReportView view;

    public PhysHistorySyncPacket(PhysicsHistoryLog.ReportView view) {
        this.view = view;
    }

    public static void encode(PhysHistorySyncPacket pkt, FriendlyByteBuf buf) {
        pkt.view.write(buf);
    }

    public static PhysHistorySyncPacket decode(FriendlyByteBuf buf) {
        return new PhysHistorySyncPacket(PhysicsHistoryLog.ReportView.read(buf));
    }

    public static void handle(PhysHistorySyncPacket pkt, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            if (FMLEnvironment.dist != Dist.CLIENT) return;
            try {
                Class.forName(CLIENT_HOOKS)
                        .getMethod("history", PhysHistorySyncPacket.class)
                        .invoke(null, pkt);
            } catch (Throwable ignored) {}
        });
        ctx.get().setPacketHandled(true);
    }
}
