package com.yourname.radaraddon.client;

import com.yourname.radaraddon.client.screen.PhysDiagScreen;
import com.yourname.radaraddon.network.PhysDiagOpenPacket;
import com.yourname.radaraddon.network.PhysDiagSyncPacket;
import com.yourname.radaraddon.network.PhysHistorySyncPacket;
import net.minecraft.client.Minecraft;

/**
 * 物理诊断包的客户端处理。由 packet 通过反射调用，避免专用服加载到 {@code Screen}。
 */
public final class PhysDiagClientHooks {

    private PhysDiagClientHooks() {}

    public static void open(PhysDiagOpenPacket pkt) {
        PhysDiagScreen screen = new PhysDiagScreen(pkt.snapshot, pkt.ops);
        screen.applyRadarDiag(pkt.radarDiag);
        Minecraft.getInstance().setScreen(screen);
    }

    public static void sync(PhysDiagSyncPacket pkt) {
        if (Minecraft.getInstance().screen instanceof PhysDiagScreen screen) {
            screen.applySnapshot(pkt.snapshot);
            screen.applyOps(pkt.ops);
            screen.applyRadarDiag(pkt.radarDiag);
        }
    }

    public static void history(PhysHistorySyncPacket pkt) {
        if (Minecraft.getInstance().screen instanceof PhysDiagScreen screen) {
            screen.applyHistory(pkt.view);
        }
    }

    public static void physHud(com.yourname.radaraddon.network.PhysTpsHudPacket pkt) {
        PhysTpsHudOverlay.apply(pkt);
    }
}
