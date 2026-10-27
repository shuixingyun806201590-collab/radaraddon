package com.yourname.radaraddon.arena.ai;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.arena.ArenaSide;
import com.yourname.radaraddon.arena.ArenaTeamRegistry;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VS2ShipOps;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Native AI bridge: always present; spawns minimal hulls and registers controllers.
 * When TAOV is also present, ArenaOps may still prefer TAOV for taov_core-* keys.
 */
public final class PvpAiBridge {

    private static final Map<Long, PvpAiController> CONTROLLERS = new ConcurrentHashMap<>();

    private PvpAiBridge() {}

    public static boolean isPresent() {
        return true;
    }

    public static boolean isSchematicLoaded(String key) {
        return PvpAiCatalog.isNative(key) && PvpAiCatalog.ALL.contains(key);
    }

    public static long spawn(ServerLevel level, String key, Vec3 at, ArenaSide side, UUID botId, String[] errOut) {
        if (level == null || at == null) {
            fail(errOut, "维度/坐标无效");
            return -1L;
        }
        if (!isSchematicLoaded(key)) {
            fail(errOut, "未知原生 AI: " + key);
            return -1L;
        }
        boolean air = PvpAiCatalog.isAir(key);
        BlockPos origin = BlockPos.containing(at.x, at.y, at.z);
        Object ship = PvpAiHullFactory.spawnHull(level, origin, air);
        if (ship == null) {
            fail(errOut, "组装 AI 船体失败");
            return -1L;
        }
        long id = VS2ReflectionHelper.getShipId(ship);
        if (id <= 0) {
            fail(errOut, "船 ID 无效");
            return -1L;
        }
        VS2ShipOps.teleportShip(level, ship, at);
        VS2ShipOps.renameShip(ship, "ai_" + PvpAiCatalog.displayName(key));
        VsPhysics.setStatic(ship, true);

        PvpAiController.Kind kind = air ? PvpAiController.Kind.AIR : PvpAiController.Kind.SURFACE;
        PvpAiController ctrl = new PvpAiController(id, side, kind, botId);
        ctrl.frozen = true;
        CONTROLLERS.put(id, ctrl);
        ArenaTeamRegistry.bindShip(id, side);
        RadarAddonMod.LOGGER.info("[PvpAi] spawned {} id={} side={}", key, id, side);
        return id;
    }

    public static void setShipStatic(long shipId, boolean st) {
        PvpAiController c = CONTROLLERS.get(shipId);
        if (c != null) c.frozen = st;
        Object ship = null;
        try {
            var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
            if (server != null) {
                for (var level : server.getAllLevels()) {
                    ship = VS2ReflectionHelper.getShipById(level, shipId);
                    if (ship != null) break;
                }
            }
        } catch (Throwable ignored) {}
        if (ship != null) VsPhysics.setStatic(ship, st);
    }

    public static void release(long shipId) {
        CONTROLLERS.remove(shipId);
        try {
            var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
            if (server == null) return;
            for (var level : server.getAllLevels()) {
                if (VS2ShipOps.deleteShipById(level, shipId)) return;
            }
        } catch (Throwable t) {
            RadarAddonMod.LOGGER.warn("[PvpAi] release failed id={}: {}", shipId, t.toString());
        }
    }

    public static void tickAll(ServerLevel level) {
        if (CONTROLLERS.isEmpty()) return;
        for (PvpAiController c : CONTROLLERS.values()) {
            try {
                c.tick(level);
            } catch (Throwable t) {
                RadarAddonMod.LOGGER.debug("[PvpAi] tick {}: {}", c.shipId, t.toString());
            }
        }
    }

    public static void clearAll() {
        for (Long id : CONTROLLERS.keySet()) {
            release(id);
        }
        CONTROLLERS.clear();
    }

    /** 关服：只丢控制器，不按 VS id 删船（id 会在另一个存档复用） */
    public static void clearControllers() {
        CONTROLLERS.clear();
    }

    private static void fail(String[] errOut, String msg) {
        if (errOut != null && errOut.length > 0) errOut[0] = msg;
    }
}
