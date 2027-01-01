package com.yourname.radaraddon.ai.tac;

import com.yourname.radaraddon.compat.taov.TaovAirFlightBridge;
import com.yourname.radaraddon.radionet.AirdropCatalog;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Route orders on existing pilots. Flight control, sensors and weapons still run on their own ticks. */
@net.minecraftforge.fml.common.Mod.EventBusSubscriber(modid = com.yourname.radaraddon.RadarAddonMod.MOD_ID)
public final class DailyFlightControl {
    private static final java.util.Set<Long> FIGHTERS = java.util.concurrent.ConcurrentHashMap.newKeySet();
    static {
        // The tactical driver's named list outlives a particular deployment of a pooled hull.
        VsPhysics.onShipPooled(id -> {
            if (FIGHTERS.remove(id)) TacRoster.name(id, false);
        });
    }

    private DailyFlightControl() {}

    @net.minecraftforge.eventbus.api.SubscribeEvent
    public static void stop(net.minecraftforge.event.server.ServerStoppingEvent event) {
        FIGHTERS.clear();
    }

    public static boolean start(ServerLevel level, Object hull, long id, boolean cargo, boolean launch,
                                Vec3 start, Vec3 goal, Vec3 anchor) {
        Vec3 from = VsPhysics.worldPos(hull);
        if (from == null) return false;
        double heading = Math.atan2(goal.x - start.x, goal.z - start.z);
        if (cargo) {
            if (GaDriver.dropOf(id) == null) {
                GaDriver.reserveDrop(id);
                if (GaDriver.drop(level, id, goal, Math.toDegrees(heading)) != null) return false;
                GaDropOrder run = GaDriver.dropOf(id);
                if (run == null) return false;
                run.heavyCargo = true;
                run.anyAboard = false;
                run.terrainFloor = Math.max(200, start.y);
                if (goal.subtract(from).horizontalDistanceSqr() <= Math.pow(AirdropCatalog.IP_DIST, 2))
                    run.phase = GaDropRun.RUN;
            }
        } else {
            FIGHTERS.add(id);
            if (TacDriver.pilot(id) == null && TacDriver.start(level, id) != null) return false;
            TacPilot pilot = TacDriver.pilot(id);
            if (pilot == null) return false;
            pilot.memory.anchor = TacSense.v(anchor);
        }
        if (launch) {
            Vec3 nose = TaovAirFlightBridge.noseWorld(level, hull);
            if (nose != null && nose.horizontalDistanceSqr() > .1 && goal.subtract(start).horizontalDistanceSqr() > 1) {
                double error = GaDropRun.stagingYaw(heading, nose.x, nose.z);
                VsPhysics.teleportPose(level, hull, from, VsPhysics.rotation(hull).rotateLocalY(error));
            }
            GaSupport.kick(level, hull, cargo ? 60 : 70);
        }
        return true;
    }

    public static void release(ServerLevel level, long id, boolean cargo) {
        if (cargo) GaDriver.endDrop(level, id, "任务结束");
        else {
            FIGHTERS.remove(id);
            TacRoster.name(id, false);
            TacDriver.stop(level, id);
        }
    }
}
