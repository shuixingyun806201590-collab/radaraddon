package com.yourname.radaraddon.vs2;

import com.yourname.radaraddon.ops.ServerOpsControl;
import com.yourname.radaraddon.ops.ServerOpsSavedData;
import com.yourname.radaraddon.shipyard.ShipYardSavedData;
import net.minecraft.server.MinecraftServer;

/**
 * vsphys 自动侵入项的总闸。手动冻结/拉船/删船仍走诊断台，不受此影响。
 */
public final class VsPhysInvasiveToggles {

    private VsPhysInvasiveToggles() {}

    public static String allOff(MinecraftServer server) {
        IslandControl.enable(false);
        PhysicsLoadGovernor.setExtremeMode(false);
        ShipQosManager.setAutoSleep(false);
        VSPhysicsSoftTuner.setEnabled(false);
        VSPhysicsSoftTuner.setSynchronizePhysics(false);
        PhysicsThreadBooster.setBoostPriority(false);
        PhysicsThreadBooster.setAffinityEnabled(false);
        PhysicsVoxelGovernor.setEnabled(false);
        if (server != null) {
            ShipYardSavedData yd = ShipYardSavedData.get(server);
            yd.autoReclaimUnclaimedWorld = false;
            yd.autoReclaimOwnerOffline = false;
            yd.autoMarketExpire = false;
            yd.autoExpireUnclaimed = false;
            yd.autoPhysRemediation = false;
            yd.setDirty();
            ServerOpsSavedData ops = ServerOpsControl.data(server);
            ops.autoClearItems = false;
            ops.autoClearMobs = false;
            ops.aiWreckEnabled = false;
            ops.setDirty();
            try {
                com.yourname.radaraddon.strike.StrikeZoneOps.setEnabled(server.overworld(), false);
            } catch (Throwable ignored) {}
        }
        return "§e已关闭全部 vsphys 自动侵入项（极致/休眠/软调档/提权/绑核/LOD/回收/市场过期/排障/清扫/炸战区/AI残骸）。手动操作仍可用。";
    }

    /**
     * 旧档 / 旧 json 一次性把调度按钮打成关。OP 之后再开会写盘，下次启动不再覆盖。
     * 不改 {@code allowPlayerMyship}。
     */
    public static void migrateOnce(MinecraftServer server) {
        try {
            PhysicsLoadGovernor.setExtremeMode(false);
            if (server != null) VSPhysicsSoftTuner.startSleep(server.isDedicatedServer());
        } catch (Throwable ignored) {}
        try {
            VSPhysicsSoftTuner.migrateDefaultOff();
        } catch (Throwable ignored) {}
        try {
            PhysicsThreadBooster.migrateDefaultOff();
        } catch (Throwable ignored) {}
        try {
            PhysicsVoxelGovernor.migrateDefaultOff();
        } catch (Throwable ignored) {}
        if (server == null) return;
        try {
            ShipYardSavedData yd = ShipYardSavedData.get(server);
            if (yd.vsphysAutoRev < 1) {
                yd.autoReclaimUnclaimedWorld = false;
                yd.autoReclaimOwnerOffline = false;
                yd.autoMarketExpire = false;
                yd.autoExpireUnclaimed = false;
                yd.autoPhysRemediation = false;
                yd.vsphysAutoRev = 1;
                yd.setDirty();
            }
        } catch (Throwable ignored) {}
        try {
            ServerOpsSavedData ops = ServerOpsControl.data(server);
            if (ops.vsphysAutoRev < 1) {
                ops.autoClearItems = false;
                ops.autoClearMobs = false;
                ops.vsphysAutoRev = 1;
                ops.setDirty();
            }
        } catch (Throwable ignored) {}
    }
}
