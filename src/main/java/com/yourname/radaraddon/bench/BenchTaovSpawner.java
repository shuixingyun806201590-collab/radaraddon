package com.yourname.radaraddon.bench;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.arena.TaovAiBridge;
import com.verr1.taov.blocks.ai_spawner.AIVehicleUnit;
import com.verr1.taov.blocks.ai_spawner.AIVehicleUnitList;
import com.verr1.taov.foundation.ai.targeting.AITargetingTypes;
import com.verr1.taov.foundation.data.battles.AIVehicleBlackboard;
import com.verr1.taov.unstable.management.AISpawnResult;
import com.verr1.taov.util.TaovAISpawningUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;
import org.joml.Quaterniond;

import java.util.ArrayList;
import java.util.List;

/**
 * 只刷 TAOV 飞机。本文件是 bench 包里唯一允许 import com.verr1 的类。
 */
public final class BenchTaovSpawner {
    private static final String[] CATS = {
            AIVehicleUnitList.COMMON_AIRCRAFT,
            AIVehicleUnitList.RAIDS,
            "taov_core:riot",
            "taov_core:common_island"
    };

    private BenchTaovSpawner() {}

    public static boolean taovLoaded() {
        return ModList.get().isLoaded("taov_core");
    }

    public static String refuseReason(String unitId) {
        if (!taovLoaded()) return "taov_core not loaded";
        AIVehicleUnit unit = find(unitId);
        if (unit == null) return "unknown unit " + unitId;
        if (missileName(unit.name)) return "missile unit refused " + unitId;
        if (!aircraft(unit)) return "not aircraft " + unitId;
        return null;
    }

    public static long spawnAircraft(ServerLevel sl, BenchCraftPose pose, int iff) {
        if (sl == null || pose == null) return 0L;
        String why = refuseReason(pose.unit());
        if (why != null) {
            RadarAddonMod.LOGGER.warn("[bench] spawn refused: {}", why);
            return 0L;
        }
        AIVehicleUnit unit = find(pose.unit());
        try {
            AIVehicleBlackboard bb = blackboard(unit, pose.team());
            Vec3 pos = new Vec3(pose.x(), pose.y(), pose.z());
            AISpawnResult r = TaovAISpawningUtils.spawnVehicleFromUnit(unit, pos, sl, bb);
            if (r == null || r.id <= 0L || r.status != AISpawnResult.Status.SUCCESS) return 0L;
            Quaterniond rot = new Quaterniond().rotationY(Math.toRadians(-pose.headingDeg()));
            TaovAiBridge.forceTeleportTo(sl, r.id, pos, rot);
            TaovAiBridge.setShipStatic(r.id, true);
            IffRegistry.setTransient(sl, r.id, iff);
            if (!TaovAiBridge.looksLikeAircraft(r.id)) {
                RadarAddonMod.LOGGER.warn("[bench] spawned {} but not aircraft, releasing", pose.unit());
                TaovAiBridge.release(r.id);
                IffRegistry.setTransient(sl, r.id, 0);
                return 0L;
            }
            return r.id;
        } catch (Throwable t) {
            RadarAddonMod.LOGGER.warn("[bench] spawn failed {}: {}", pose.unit(), t.toString());
            return 0L;
        }
    }

    public static List<String> listAircraft() {
        List<String> out = new ArrayList<>();
        if (!taovLoaded()) return out;
        for (String cat : CATS) {
            try {
                List<AIVehicleUnit> raw = AIVehicleUnitList.get(cat);
                if (raw == null) continue;
                for (AIVehicleUnit u : TaovAISpawningUtils.filterVehiclesFromType(raw, TaovAISpawningUtils.AIRCRAFT)) {
                    if (u == null || missileName(u.name)) continue;
                    out.add(u.namespace + ":" + u.name);
                }
            } catch (Throwable ignored) {}
        }
        return out;
    }

    static AIVehicleUnit find(String unitId) {
        if (unitId == null || unitId.isEmpty() || !taovLoaded()) return null;
        for (String cat : CATS) {
            try {
                List<AIVehicleUnit> raw = AIVehicleUnitList.get(cat);
                if (raw == null) continue;
                for (AIVehicleUnit u : raw) {
                    if (u == null) continue;
                    String id = u.namespace + ":" + u.name;
                    if (unitId.equals(id) || unitId.equals(u.name)) return u;
                }
            } catch (Throwable ignored) {}
        }
        return null;
    }

    private static boolean aircraft(AIVehicleUnit unit) {
        try {
            List<AIVehicleUnit> air = TaovAISpawningUtils.filterVehiclesFromType(
                    List.of(unit), TaovAISpawningUtils.AIRCRAFT);
            return air != null && !air.isEmpty();
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean missileName(String name) {
        if (name == null || name.isEmpty()) return false;
        String n = name.toLowerCase();
        return n.contains("krwqm") || n.contains("noxes");
    }

    private static AIVehicleBlackboard blackboard(AIVehicleUnit unit, String team) {
        AIVehicleBlackboard bb = AIVehicleBlackboard.getDefault();
        bb.namespace = unit.namespace;
        bb.name = unit.name;
        bb.type = unit.vehicleType;
        bb.profession = unit.profession;
        bb.strength = unit.strengthReference;
        bb.generateDistance = 1800;
        bb.team = "bench_" + team;
        bb.targetingType = AITargetingTypes.NORMAL;
        bb.isInBattle = true;
        bb.isFriendly = false;
        bb.dropLoots = false;
        bb.maxTime = -1;
        return bb;
    }
}
