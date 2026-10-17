package com.yourname.radaraddon.bench;

import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.ai.AiFarKeep;
import com.yourname.radaraddon.arena.TaovAiBridge;
import com.yourname.radaraddon.deadlystrike.DsPolicyStore;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.verr1.taov.blocks.ai_spawner.AIVehicleUnit;
import com.verr1.taov.blocks.ai_spawner.AIVehicleUnitList;
import com.verr1.taov.foundation.ai.targeting.AITargetingTypes;
import com.verr1.taov.foundation.data.battles.AIVehicleBlackboard;
import com.verr1.taov.unstable.AIServer;
import com.verr1.taov.unstable.data.schematic.SchematicKey;
import com.verr1.taov.unstable.management.AISpawnResult;
import com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork;
import com.verr1.taov.util.TaovAISpawningUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 刷 TAOV 飞机（EW-11）与舰船目标（W3，经 TaovAiBridge 按原理图键）。
 * 本文件是 bench 包里唯一允许 import com.verr1 的类。
 */
public final class BenchTaovSpawner {
    private static final String[] CATS = {
            AIVehicleUnitList.COMMON_AIRCRAFT,
            AIVehicleUnitList.RAIDS,
            "taov_core:riot",
            "taov_core:common_island",
            "radaraddon:custom",
            "radaraddon:bundled"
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
        if (unit == null) return 0L;
        try {
            Vec3 pos = new Vec3(pose.x(), pose.y(), pose.z());
            int poolBefore = poolSize();
            int nearBefore = countAircraftNear(sl, pos, 400.0);
            String err = null;
            long id = managerSpawn(sl, unit, pos, pose.headingDeg());
            if (id <= 0L) {
                err = ensurePool(sl, unit);
                id = managerSpawn(sl, unit, pos, pose.headingDeg());
            }
            double jump = -1.0;
            if (id > 0L) {
                Object beforeTp = VS2ReflectionHelper.getShipById(sl, id);
                Vec3 old = beforeTp == null ? null : VS2ReflectionHelper.getShipPos(beforeTp);
                if (old != null) jump = old.distanceTo(pos);
                attachBlackboard(id, unit, pose.team());
                DsPolicyStore.rememberSchematic(id, unit.namespace, unit.name);
                IffRegistry.setTransient(sl, id, iff);
                Quaterniond rot = new Quaterniond().rotationY(Math.toRadians(-pose.headingDeg()));
                TaovAiBridge.forceTeleportTo(sl, id, pos, rot);
                TaovAiBridge.setShipStatic(id, true);
                Object ship = VS2ReflectionHelper.getShipById(sl, id);
                if (ship != null) AiFarKeep.touch(sl, ship, id, null);
            }
            boolean air = id > 0L && TaovAiBridge.looksLikeAircraft(id);
            Object found = id > 0L ? VS2ReflectionHelper.getShipById(sl, id) : null;
            int nearAfter = countAircraftNear(sl, pos, 400.0);
            // #region agent log
            dbg("H-pool-reuse", "BenchTaovSpawner.spawnAircraft", "manager once",
                    "{\"unit\":\"" + pose.unit() + "\",\"path\":\"manager\",\"id\":" + id
                            + ",\"air\":" + air + ",\"iff\":" + iff + ",\"team\":\"" + pose.team()
                            + "\",\"shipFound\":" + (found != null) + ",\"frozen\":true"
                            + ",\"hdg\":" + pose.headingDeg()
                            + ",\"poolBefore\":" + poolBefore + ",\"poolAfter\":" + poolSize()
                            + ",\"nearBefore\":" + nearBefore + ",\"nearAfter\":" + nearAfter
                            + ",\"deltaNear\":" + (nearAfter - nearBefore)
                            + ",\"jump\":" + jump
                            + ",\"sx\":" + pos.x + ",\"sy\":" + pos.y + ",\"sz\":" + pos.z
                            + ",\"err\":\"" + (err == null ? "" : err.replace('\"', '\'')) + "\"}");
            // #endregion
            if (id <= 0L) {
                RadarAddonMod.LOGGER.warn("[bench] manager spawn produced no ship: {} err={}", pose.unit(), err);
                return 0L;
            }
            return id;
        } catch (Throwable t) {
            RadarAddonMod.LOGGER.warn("[bench] spawn failed {}: {}", pose.unit(), t.toString());
            return 0L;
        }
    }

    private static String ensurePool(ServerLevel sl, AIVehicleUnit unit) {
        try {
            SchematicKey key = new SchematicKey(unit.namespace, unit.name);
            if (AIServer.SCHEMATICS_MANAGER.getLoaded(key) == null) {
                return "schematic missing " + key.getFullName();
            }
            var avail = AIServer.MANAGER.listAvailableAI();
            if (avail == null || avail.isEmpty()) {
                AIServer.MANAGER.joinPool(key, sl);
            }
            return null;
        } catch (Throwable t) {
            return t.toString();
        }
    }

    private static long managerSpawn(ServerLevel sl, AIVehicleUnit unit, Vec3 pos, double headingDeg) {
        try {
            SchematicKey key = new SchematicKey(unit.namespace, unit.name);
            Quaterniond rot = new Quaterniond().rotationY(Math.toRadians(-headingDeg));
            AISpawnResult r = AIServer.MANAGER.spawn(key, new Vector3d(pos.x, pos.y, pos.z), rot);
            return r == null ? 0L : r.id;
        } catch (Throwable t) {
            RadarAddonMod.LOGGER.warn("[bench] manager spawn {}: {}", unit.name, t.toString());
            return 0L;
        }
    }

    private static void attachBlackboard(long id, AIVehicleUnit unit, String team) {
        try {
            var opt = AIServer.MANAGER.getShipOf(id);
            if (opt == null || opt.isEmpty()) return;
            AIBlockNetwork network = AIBlockNetwork.get(opt.get());
            if (network == null) return;
            network.getAttachedData().set(TaovAISpawningUtils.AI_INFO, blackboard(unit, team));
        } catch (Throwable ignored) {
        }
    }

    static int countAircraftNear(ServerLevel sl, Vec3 pos, double radius) {
        if (sl == null || pos == null) return 0;
        int n = 0;
        try {
            for (Object ship : VS2ReflectionHelper.getAllShips(sl)) {
                long id = VS2ReflectionHelper.getShipId(ship);
                if (id <= 0L || !TaovAiBridge.looksLikeAircraft(id)) continue;
                Vec3 at = VS2ReflectionHelper.getShipPos(ship);
                if (at == null) continue;
                if (Math.hypot(at.x - pos.x, at.z - pos.z) <= radius) n++;
            }
        } catch (Throwable ignored) {
        }
        return n;
    }

    private static int poolSize() {
        try {
            var avail = AIServer.MANAGER.listAvailableAI();
            return avail == null ? -1 : avail.size();
        } catch (Throwable t) {
            return -2;
        }
    }

    // #region agent log
    private static void dbg(String hypothesisId, String location, String message, String dataJson) {
        try {
            String line = "{\"sessionId\":\"a1aecd\",\"runId\":\"post-fix\",\"hypothesisId\":\"" + hypothesisId
                    + "\",\"location\":\"" + location + "\",\"message\":\"" + message
                    + "\",\"data\":" + dataJson + ",\"timestamp\":" + System.currentTimeMillis() + "}\n";
            if (com.yourname.radaraddon.debug.DebugProbe.ON) java.nio.file.Files.writeString(java.nio.file.Path.of("D:/5/debug-a1aecd.log"), line,
                    java.nio.charset.StandardCharsets.UTF_8,
                    java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
        } catch (Throwable ignored) {
        }
    }
    // #endregion

    /** W3：舰船目标能否生成（只查 TAOV 与原理图是否已加载）。null = 可以。 */
    public static String shipRefuseReason(String schematicKey) {
        if (!taovLoaded()) return "taov_core not loaded";
        if (!TaovAiBridge.isPresent()) return "TAOV AI bridge unavailable";
        if (!TaovAiBridge.isSchematicLoaded(schematicKey)) return "schematic not loaded " + schematicKey;
        return null;
    }

    /**
     * W3：按原理图键从 AI 池生成舰船目标：TaovAiBridge.spawn → forceTeleportTo 摆航向 → IFF →
     * 静止（SETTLE 期间全体静止；stayStatic=false 的队由 BenchRunner 在 SETTLE 结束时解除）。
     * 失败返回 0；生成后中途出错则立即 release，不留池船。
     */
    public static long spawnShip(ServerLevel sl, BenchCraftPose pose, int iff) {
        if (sl == null || pose == null) return 0L;
        String why = shipRefuseReason(pose.unit());
        if (why != null) {
            RadarAddonMod.LOGGER.warn("[bench] ship spawn refused: {}", why);
            return 0L;
        }
        long id = 0L;
        try {
            Vec3 pos = new Vec3(pose.x(), pose.y(), pose.z());
            String[] err = new String[1];
            id = TaovAiBridge.spawn(sl, pose.unit(), pos, err);
            if (id <= 0L) {
                RadarAddonMod.LOGGER.warn("[bench] ship spawn failed {}: {}", pose.unit(), err[0]);
                return 0L;
            }
            Quaterniond rot = new Quaterniond().rotationY(Math.toRadians(-pose.headingDeg()));
            TaovAiBridge.forceTeleportTo(sl, id, pos, rot);
            IffRegistry.setTransient(sl, id, iff);
            TaovAiBridge.setShipStatic(id, true);
            return id;
        } catch (Throwable t) {
            RadarAddonMod.LOGGER.warn("[bench] ship spawn failed {}", pose.unit(), t);
            if (id > 0L) {
                try {
                    IffRegistry.setTransient(sl, id, 0);
                    TaovAiBridge.release(id);
                } catch (Throwable t2) {
                    RadarAddonMod.LOGGER.warn("[bench] release after failed ship spawn id={}", id, t2);
                }
            }
            return 0L;
        }
    }

    /** W3：{@code /radar_bench ships} 列出的原理图键（ns-name）。 */
    public static List<String> listShipKeys() {
        return TaovAiBridge.listLoadedKeys();
    }

    public static List<String> listAircraft() {
        List<String> out = new ArrayList<>();
        if (!taovLoaded()) return out;
        for (AIVehicleUnit u : allUnits()) {
            if (u == null || missileName(u.name) || !aircraft(u)) continue;
            String id = u.namespace + ":" + u.name;
            if (!out.contains(id)) out.add(id);
        }
        return out;
    }

    static AIVehicleUnit find(String unitId) {
        if (unitId == null || unitId.isEmpty() || !taovLoaded()) return null;
        String want = unitId.trim();
        if (want.startsWith("<") && want.endsWith(">") && want.length() > 2) {
            want = want.substring(1, want.length() - 1).trim();
        }
        for (AIVehicleUnit u : allUnits()) {
            if (u == null) continue;
            String id = u.namespace + ":" + u.name;
            if (want.equals(id) || want.equals(u.name)) return u;
        }
        return null;
    }

    /** TAOV 原表 + 本模组编制（bundled.json / radaraddon:custom）。 */
    private static List<AIVehicleUnit> allUnits() {
        List<AIVehicleUnit> out = new ArrayList<>();
        Set<String> cats = new LinkedHashSet<>();
        for (String cat : CATS) cats.add(cat);
        try {
            Class<?> loaderClz = Class.forName("com.verr1.taov.blocks.ai_spawner.AIVehicleUnitLoader");
            Object instance = loaderClz.getField("INSTANCE").get(null);
            Object raw = loaderClz.getMethod("view").invoke(instance);
            if (raw instanceof java.util.Map<?, ?> map) {
                for (Object k : map.keySet()) {
                    if (k != null) cats.add(String.valueOf(k));
                }
            }
        } catch (Throwable ignored) {}
        for (String cat : cats) {
            try {
                List<AIVehicleUnit> raw = AIVehicleUnitList.get(cat);
                if (raw != null) out.addAll(raw);
            } catch (Throwable ignored) {}
        }
        return out;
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
        if (n.contains("fox")) return false;
        return n.equals("krwqm");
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
