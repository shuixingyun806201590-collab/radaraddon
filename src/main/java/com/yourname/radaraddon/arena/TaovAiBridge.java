package com.yourname.radaraddon.arena;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.combat.ShipLostReason;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VS2ShipOps;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 反射桥接 TAOV AI 池：列示意图 / 生成到指定维度 / 打队伍标签 / discard 回收。
 */
public final class TaovAiBridge {

    public static final String ARENA_SIDE_KEY = "radaraddon:arena_side";

    private static boolean resolved;
    private static boolean present;
    private static Class<?> schematicKeyClz;
    private static Class<?> aiServerClz;
    private static Class<?> addressClz;
    private static Class<?> blackboardClz;
    private static Class<?> aiBlockNetClz;
    private static Class<?> spawnResultClz;
    private static Class<?> poolClz;
    private static Method getLoaded;
    private static Method listNamespaces;
    private static Method listNames;
    private static Method joinPool;
    private static Method spawn3;
    private static Method spawnById;
    private static Method getShipOf;
    private static Method listAvailableAI;
    private static Method dimensionOf;
    private static Method discard;
    private static Method unMarkAI;
    private static Method networkGet;
    private static Method attachedData;
    private static Method bbSet;
    private static Method bbGet;
    private static Method forEachObject;
    private static Constructor<?> keyCtor;
    private static Constructor<?> addressCtor;
    private static Field managerField;
    private static Field schematicsField;
    private static Field spawnIdField;
    private static Field spawnStatusField;
    private static Field persistentField;
    private static Field availableField;

    private TaovAiBridge() {}

    public static boolean isPresent() {
        ensure();
        return present;
    }

    private static synchronized void ensure() {
        if (resolved) return;
        resolved = true;
        try {
            schematicKeyClz = Class.forName("com.verr1.taov.unstable.data.schematic.SchematicKey");
            aiServerClz = Class.forName("com.verr1.taov.unstable.AIServer");
            addressClz = Class.forName("com.verr1.taov.unstable.ai.core.Address");
            blackboardClz = Class.forName("com.verr1.taov.unstable.ai.core.Blackboard");
            aiBlockNetClz = Class.forName("com.verr1.taov.unstable.valkyrienskies.attachments.AIBlockNetwork");
            spawnResultClz = Class.forName("com.verr1.taov.unstable.management.AISpawnResult");
            poolClz = Class.forName("com.verr1.taov.unstable.management.AIPool");
            Class<?> v3dc = Class.forName("org.joml.Vector3dc");
            Class<?> qdc = Class.forName("org.joml.Quaterniondc");

            keyCtor = schematicKeyClz.getConstructor(String.class, String.class);
            addressCtor = addressClz.getConstructor(String.class, Class.class);

            managerField = aiServerClz.getField("MANAGER");
            schematicsField = aiServerClz.getField("SCHEMATICS_MANAGER");
            Object schematics = schematicsField.get(null);
            listNamespaces = schematics.getClass().getMethod("getAvailableNamespaces");
            listNames = schematics.getClass().getMethod("getAvailableNames", String.class);
            getLoaded = schematics.getClass().getMethod("getLoaded", schematicKeyClz);

            joinPool = poolClz.getMethod("joinPool", schematicKeyClz, ServerLevel.class);
            spawn3 = poolClz.getMethod("spawn", schematicKeyClz, v3dc, qdc);
            spawnById = poolClz.getMethod("spawn", long.class, schematicKeyClz, v3dc, qdc, v3dc, v3dc);
            getShipOf = poolClz.getMethod("getShipOf", long.class);
            listAvailableAI = poolClz.getMethod("listAvailableAI");
            dimensionOf = poolClz.getMethod("dimensionOf", long.class);
            discard = poolClz.getMethod("discard", long.class);
            unMarkAI = poolClz.getMethod("unMarkAI", long.class);

            networkGet = aiBlockNetClz.getMethod("get", Class.forName("org.valkyrienskies.core.api.ships.ServerShip"));
            attachedData = aiBlockNetClz.getMethod("getAttachedData");
            bbSet = blackboardClz.getMethod("set", addressClz, Object.class);
            bbGet = blackboardClz.getMethod("get", addressClz);
            try {
                forEachObject = aiBlockNetClz.getMethod("forEachObject", Class.class, java.util.function.Consumer.class);
            } catch (NoSuchMethodException ignored) {
                forEachObject = null;
            }

            persistentField = poolClz.getDeclaredField("persistent");
            persistentField.setAccessible(true);
            availableField = poolClz.getDeclaredField("availableAI");
            availableField.setAccessible(true);

            spawnIdField = spawnResultClz.getField("id");
            spawnStatusField = spawnResultClz.getField("status");

            present = true;
        } catch (Throwable t) {
            present = false;
            RadarAddonMod.LOGGER.warn("[ArenaAI] TAOV bridge unavailable: {}", t.toString());
        }
    }

    public static List<String> listLoadedKeys() {
        ensure();
        if (!present) return Collections.emptyList();
        try {
            Object schematics = schematicsField.get(null);
            @SuppressWarnings("unchecked")
            List<String> ns = (List<String>) listNamespaces.invoke(schematics);
            List<String> out = new ArrayList<>();
            if (ns == null) return out;
            for (String n : ns) {
                @SuppressWarnings("unchecked")
                List<String> names = (List<String>) listNames.invoke(schematics, n);
                if (names == null) continue;
                for (String name : names) {
                    out.add(n + "-" + name);
                }
            }
            out.sort(String.CASE_INSENSITIVE_ORDER);
            return out;
        } catch (Throwable t) {
            return Collections.emptyList();
        }
    }

    public static boolean isSchematicLoaded(String fullKey) {
        ensure();
        if (!present) return false;
        try {
            Object key = makeKey(fullKey);
            if (key == null) return false;
            return getLoaded.invoke(schematicsField.get(null), key) != null;
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * True only when TAOV is there and says this schematic is not loaded (false when the bridge cannot tell).
     * A spawn from a pool row whose schematic is missing does not just fail: TAOV logs "Failed to repair AI ship ... Abort spawn" and
     * leaves the pool's one-block blank hull flying as that aircraft, its full thrust on 100 kg (10-24: TPS 1, then out of memory).
     */
    public static boolean schematicMissing(String fullKey) {
        ensure();
        if (!present) return false;
        try {
            Object key = makeKey(fullKey);
            return key != null && getLoaded.invoke(schematicsField.get(null), key) == null;
        } catch (Throwable t) {
            return false;
        }
    }

    /**
     * 在指定维度生成 AI 舰，并强制传送到该维度坐标。
     */
    public static long spawn(ServerLevel level, String fullKey, Vec3 pos, String[] errOut) {
        ensure();
        if (!present) {
            fail(errOut, "未安装 taov_core");
            return -1L;
        }
        try {
            Object manager = managerField.get(null);
            if (manager == null) {
                fail(errOut, "AIPool 未初始化");
                return -1L;
            }
            Object key = makeKey(fullKey);
            if (key == null) {
                fail(errOut, "示意图 key 无效");
                return -1L;
            }
            if (getLoaded.invoke(schematicsField.get(null), key) == null) {
                fail(errOut, "示意图未加载: " + fullKey);
                return -1L;
            }

            String wantDim = level.dimension().location().toString();
            long poolId = pickAvailableInDimension(manager, wantDim);
            if (poolId < 0) {
                Object blank = makeKey("taov-blank");
                if (blank == null) blank = key;
                joinPool.invoke(manager, blank, level);
                poolId = pickAvailableInDimension(manager, wantDim);
            }
            if (poolId < 0) {
                // 仍无：任意池位 + 事后强制跨维传送
                joinPool.invoke(manager, key, level);
                poolId = pickAnyAvailable(manager);
            }
            if (poolId < 0) {
                fail(errOut, "AI 池为空，无法生成");
                return -1L;
            }

            Vector3d jPos = new Vector3d(pos.x, pos.y, pos.z);
            Quaterniond rot = new Quaterniond();
            Vector3d zero = new Vector3d();
            Object result = spawnById.invoke(manager, poolId, key, jPos, rot, zero, zero);
            Enum<?> status = (Enum<?>) spawnStatusField.get(result);
            long id = spawnIdField.getLong(result);

            if (status == null || !"SUCCESS".equals(status.name()) || id < 0) {
                // 回退旧 spawn3
                result = spawn3.invoke(manager, key, jPos, rot);
                status = (Enum<?>) spawnStatusField.get(result);
                id = spawnIdField.getLong(result);
            }
            if (status == null || !"SUCCESS".equals(status.name()) || id < 0) {
                fail(errOut, "生成失败: " + (status == null ? "?" : status.name()));
                return -1L;
            }

            forceTeleportTo(level, id, pos, rot);
            return id;
        } catch (Throwable t) {
            RadarAddonMod.LOGGER.error("[ArenaAI] spawn failed", t);
            fail(errOut, t.getClass().getSimpleName() + ": " + t.getMessage());
            return -1L;
        }
    }

    /**
     * Equivalent of {@code /cai join taov blank}: when this dimension has no free pool slot, join one blank slot so a spawn can take it.
     * Only when none is free, so at most one idle blank (single-block VS hull) exists at a time; never a pile of them.
     */
    public static boolean ensurePoolSlot(ServerLevel level) {
        ensure();
        if (!present || level == null) return false;
        try {
            Object manager = managerField.get(null);
            if (manager == null) return false;
            String dim = level.dimension().location().toString();
            if (pickAvailableInDimension(manager, dim) >= 0) return true;
            Object blank = makeKey("taov-blank");
            if (blank == null) return false;
            joinPool.invoke(manager, blank, level);
            return pickAvailableInDimension(manager, dim) >= 0;
        } catch (Throwable t) {
            RadarAddonMod.LOGGER.warn("[TAOV] pool join failed: {}", t.toString());
            return false;
        }
    }

    private static final java.util.HashSet<Long> POOLED = new java.util.HashSet<>();
    private static long pooledAt = Long.MIN_VALUE;

    /**
     * A hull parked in TAOV's pool, waiting for a blueprint (user 10-25 log: pooled hulls 313 / 314, still carrying an old
     * blueprint's brain block but no racks, "RTB"ed every session and deleted by DsRtbRefresh, emptying the pool /cai spawn draws
     * from). The set of pooled ids is read again at most once a second. Server thread.
     */
    public static boolean pooled(long shipId) {
        if (shipId <= 0L) return false;
        long now = System.nanoTime();
        if (now - pooledAt > 1_000_000_000L || pooledAt == Long.MIN_VALUE) {
            pooledAt = now;
            POOLED.clear();
            ensure();
            if (present) {
                try {
                    Object manager = managerField.get(null);
                    @SuppressWarnings("unchecked")
                    List<Long> avail = manager == null ? null : (List<Long>) listAvailableAI.invoke(manager);
                    if (avail != null) for (Long id : avail) if (id != null) POOLED.add(id);
                } catch (Throwable ignored) {
                }
            }
        }
        return POOLED.contains(shipId);
    }

    /**
     * Ship ids parked in TAOV's pool right now (read fresh, not the 1 s cache of {@link #pooled}: a hull a spawn took a moment ago must
     * not still look free). Empty when TAOV is unavailable. Server thread (CampaignBodies.reclaimHulls).
     */
    public static java.util.Set<Long> availableNow() {
        ensure();
        if (!present) return java.util.Collections.emptySet();
        try {
            Object manager = managerField.get(null);
            @SuppressWarnings("unchecked")
            List<Long> avail = manager == null ? null : (List<Long>) listAvailableAI.invoke(manager);
            if (avail == null || avail.isEmpty()) return java.util.Collections.emptySet();
            java.util.Set<Long> out = new java.util.HashSet<>();
            for (Long id : avail) if (id != null) out.add(id);
            return out;
        } catch (Throwable t) {
            return java.util.Collections.emptySet();
        }
    }

    /** Pooled (ready) hulls in this dimension, or -1 when TAOV is unavailable (CampaignPoolWarm). */
    public static int availableInDimension(ServerLevel level) {
        ensure();
        if (!present || level == null) return -1;
        try {
            Object manager = managerField.get(null);
            if (manager == null) return -1;
            @SuppressWarnings("unchecked")
            List<Long> avail = (List<Long>) listAvailableAI.invoke(manager);
            if (avail == null) return 0;
            String want = normalizeDim(level.dimension().location().toString());
            int n = 0;
            for (Long id : avail) if (id != null && dimsMatch(want, normalizeDim(String.valueOf(dimensionOf.invoke(manager, id.longValue()))))) n++;
            return n;
        } catch (Throwable t) {
            return -1;
        }
    }

    /** Builds one blank hull into TAOV's pool now (the slow part of a spawn: VS assembly plus parking it), ahead of need. */
    public static boolean joinBlank(ServerLevel level) {
        ensure();
        if (!present || level == null) return false;
        try {
            Object manager = managerField.get(null);
            Object blank = makeKey("taov-blank");
            if (manager == null || blank == null) return false;
            joinPool.invoke(manager, blank, level);
            return true;
        } catch (Throwable t) {
            RadarAddonMod.LOGGER.warn("[TAOV] pool warm-up failed: {}", t.toString());
            return false;
        }
    }

    private static long pickAvailableInDimension(Object manager, String wantDim) throws Exception {
        @SuppressWarnings("unchecked")
        List<Long> avail = (List<Long>) listAvailableAI.invoke(manager);
        if (avail == null) return -1L;
        String want = normalizeDim(wantDim);
        for (Long id : avail) {
            if (id == null) continue;
            String dim = String.valueOf(dimensionOf.invoke(manager, id.longValue()));
            if (dimsMatch(want, normalizeDim(dim))) return id;
        }
        return -1L;
    }

    private static long pickAnyAvailable(Object manager) throws Exception {
        @SuppressWarnings("unchecked")
        List<Long> avail = (List<Long>) listAvailableAI.invoke(manager);
        if (avail == null || avail.isEmpty()) return -1L;
        return avail.get(0);
    }

    private static String normalizeDim(String dim) {
        if (dim == null) return "";
        String d = dim.trim();
        if (d.startsWith("minecraft:dimension:")) return d.substring("minecraft:dimension:".length());
        return d;
    }

    private static boolean dimsMatch(String a, String b) {
        if (a.equals(b)) return true;
        ResourceLocation ra = ResourceLocation.tryParse(a);
        ResourceLocation rb = ResourceLocation.tryParse(b);
        return ra != null && ra.equals(rb);
    }

    /** 强制把船传送到目标维度坐标（修复池船 claim 仍在主世界的问题） */
    public static void forceTeleportTo(ServerLevel level, long shipId, Vec3 pos, Quaterniond rot) {
        ensure();
        if (!present || level == null || shipId <= 0 || pos == null) return;
        try {
            Object manager = managerField.get(null);
            @SuppressWarnings("unchecked")
            Optional<?> opt = (Optional<?>) getShipOf.invoke(manager, shipId);
            if (opt == null || opt.isEmpty()) return;
            Object ship = opt.get();
            String dim = level.dimension().location().toString();
            Object world = VS2ShipOps.getShipObjectWorld(level);
            if (world == null) {
                VS2ShipOps.teleportShip(level, ship, pos);
                return;
            }
            Class<?> v3dc = Class.forName("org.joml.Vector3dc");
            Class<?> qdc = Class.forName("org.joml.Quaterniondc");
            Class<?> impl = Class.forName("org.valkyrienskies.core.impl.game.ShipTeleportDataImpl");
            Vector3d p = new Vector3d(pos.x, pos.y, pos.z);
            Quaterniond r = rot != null ? rot : new Quaterniond();
            Vector3d z = new Vector3d();
            Object data = impl.getConstructor(v3dc, qdc, v3dc, v3dc, String.class, Double.class)
                    .newInstance(p, r, z, z, dim, Double.valueOf(1.0));
            Method tp = null;
            for (Method m : world.getClass().getMethods()) {
                if ("teleportShip".equals(m.getName()) && m.getParameterCount() == 2) {
                    tp = m;
                    break;
                }
            }
            if (tp != null) {
                tp.invoke(world, ship, data);
            } else {
                VS2ShipOps.teleportShip(level, ship, pos);
            }
        } catch (Throwable t) {
            Throwable cause = t.getCause() != null ? t.getCause() : t;
            RadarAddonMod.LOGGER.warn("[ArenaAI] forceTeleport failed id={}: {}", shipId, cause.toString());
            Object ship = VS2ReflectionHelper.getShipById(level, shipId);
            VS2ShipOps.teleportShip(level, ship, pos);
        }
    }

    public static void setShipStatic(long shipId, boolean st) {
        ensure();
        if (!present || shipId <= 0) return;
        try {
            Object manager = managerField.get(null);
            @SuppressWarnings("unchecked")
            Optional<?> opt = (Optional<?>) getShipOf.invoke(manager, shipId);
            if (opt == null || opt.isEmpty()) return;
            // 必须走 VsPhysics：同步 GameTickForceApplier.toBeStatic
            VsPhysics.setStatic(opt.get(), st);
        } catch (Throwable t) {
            RadarAddonMod.LOGGER.warn("[ArenaAI] setStatic failed id={}: {}", shipId, t.toString());
        }
    }

    /** 船上是否挂有空战脑（抬高部署用） */
    public static boolean looksLikeAircraft(long shipId) {
        ensure();
        if (!present || shipId <= 0) return false;
        try {
            Object manager = managerField.get(null);
            @SuppressWarnings("unchecked")
            Optional<?> opt = (Optional<?>) getShipOf.invoke(manager, shipId);
            if (opt == null || opt.isEmpty()) return false;
            Object network = networkGet.invoke(null, opt.get());
            if (network == null || forEachObject == null) return false;
            boolean[] found = {false};
            Class<?> airClz = Class.forName("com.verr1.taov.blocks.ai_air.AIAirBlockEntity");
            forEachObject.invoke(network, airClz, (java.util.function.Consumer<Object>) o -> found[0] = true);
            if (found[0]) return true;
            try {
                Class<?> cruiser = Class.forName("com.verr1.taov.unstable.blocks.cruiser.CruiserBlockEntity");
                forEachObject.invoke(network, cruiser, (java.util.function.Consumer<Object>) o -> found[0] = true);
            } catch (ClassNotFoundException ignored) {}
            return found[0];
        } catch (Throwable t) {
            return false;
        }
    }

    public static void tagArenaSide(long shipId, ArenaSide side) {
        ensure();
        if (!present || side == null || side == ArenaSide.NONE) return;
        try {
            Object manager = managerField.get(null);
            @SuppressWarnings("unchecked")
            Optional<?> opt = (Optional<?>) getShipOf.invoke(manager, shipId);
            if (opt == null || opt.isEmpty()) return;
            Object ship = opt.get();
            Object network = networkGet.invoke(null, ship);
            if (network == null) return;
            Object bb = attachedData.invoke(network);
            Object address = addressCtor.newInstance(ARENA_SIDE_KEY, String.class);
            bbSet.invoke(bb, address, side.name());
            markKeepAlive(network);
        } catch (Throwable t) {
            RadarAddonMod.LOGGER.warn("[ArenaAI] tagArenaSide failed: {}", t.toString());
        }
    }

    /**
     * 标记对战 AI：isInBattle + 拉大 expireDistance，配合 Mixin 防「玩家过远删除」。
     */
    private static void markKeepAlive(Object network) {
        try {
            Class<?> addrClz = Class.forName("com.verr1.taov.unstable.ai.core.Address");
            Class<?> vehicleBbClz = Class.forName("com.verr1.taov.foundation.data.battles.AIVehicleBlackboard");
            Object aiInfoAddr = Class.forName("com.verr1.taov.util.TaovAISpawningUtils")
                    .getField("AI_INFO").get(null);
            Object shipBb = attachedData.invoke(network);
            Object vehicleInfo = bbGet.invoke(shipBb, aiInfoAddr);
            if (vehicleInfo == null) {
                vehicleInfo = vehicleBbClz.getMethod("getDefault").invoke(null);
                bbSet.invoke(shipBb, aiInfoAddr, vehicleInfo);
            }
            vehicleBbClz.getField("isInBattle").setBoolean(vehicleInfo, true);
            vehicleBbClz.getField("hasBelonging").setBoolean(vehicleInfo, true);
        } catch (Throwable t) {
            RadarAddonMod.LOGGER.warn("[ArenaAI] markKeepAlive blackboard: {}", t.toString());
        }
        if (forEachObject == null) return;
        try {
            Class<?> mgrClz = Class.forName("com.verr1.taov.blocks.ai_manager.AIManagerBlockEntity");
            double dist = Math.max(ArenaConfig.AI_ACQUIRE_RANGE * 2.0, 8000.0);
            forEachObject.invoke(network, mgrClz, (java.util.function.Consumer<Object>) be -> {
                try {
                    be.getClass().getMethod("setExpireDistance", double.class).invoke(be, dist);
                    be.getClass().getMethod("setLifetime", int.class).invoke(be, -1);
                    Field npc = be.getClass().getDeclaredField("noPlayerCounts");
                    npc.setAccessible(true);
                    npc.setInt(be, 0);
                } catch (Throwable ignored) {}
            });
        } catch (Throwable t) {
            RadarAddonMod.LOGGER.warn("[ArenaAI] markKeepAlive manager: {}", t.toString());
        }
    }

    public static ArenaSide readArenaSide(Object serverShip) {
        ensure();
        if (!present || serverShip == null) return ArenaSide.NONE;
        try {
            Object network = networkGet.invoke(null, serverShip);
            if (network == null) return ArenaSide.NONE;
            Object bb = attachedData.invoke(network);
            Object address = addressCtor.newInstance(ARENA_SIDE_KEY, String.class);
            Object val = bbGet.invoke(bb, address);
            if (val instanceof String s) {
                try {
                    return ArenaSide.valueOf(s);
                } catch (Exception ignored) {}
            }
        } catch (Throwable ignored) {}
        return ArenaSide.NONE;
    }

    /**
     * 基准清场：卸 TAOV 标记并删 VS 船。不要 discard 回池——战损船体回池后下一局会原船传送，表现为失控。
     */
    public static boolean purge(ServerLevel sl, long shipId) {
        ensure();
        boolean unmarked = false;
        boolean deleted = false;
        if (present && shipId > 0L) {
            try {
                Object manager = managerField.get(null);
                if (manager != null) {
                    try {
                        unMarkAI.invoke(manager, shipId);
                        unmarked = true;
                    } catch (Throwable ignored) {
                    }
                    try {
                        @SuppressWarnings("unchecked")
                        Map<Long, ?> persistent = (Map<Long, ?>) persistentField.get(manager);
                        @SuppressWarnings("unchecked")
                        Set<Long> available = (Set<Long>) availableField.get(manager);
                        if (persistent != null) persistent.remove(shipId);
                        if (available != null) available.remove(shipId);
                    } catch (Throwable ignored) {
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        if (sl != null && shipId > 0L) {
            Object ship = VS2ReflectionHelper.getShipById(sl, shipId);
            if (ship != null) {
                deleted = VS2ShipOps.deleteShip(sl, ship, ShipLostReason.DISCARDED);
            }
        }
        // #region agent log
        try {
            boolean still = sl != null && VS2ReflectionHelper.getShipById(sl, shipId) != null;
            String json = "{\"sessionId\":\"a1aecd\",\"runId\":\"purge\",\"hypothesisId\":\"H-pool-reuse\""
                    + ",\"location\":\"TaovAiBridge.purge\",\"message\":\"purge\""
                    + ",\"timestamp\":" + System.currentTimeMillis() + ",\"data\":{"
                    + "\"id\":" + shipId + ",\"unmarked\":" + unmarked + ",\"deleted\":" + deleted
                    + ",\"still\":" + still + "}}\n";
            if (com.yourname.radaraddon.debug.DebugProbe.ON) java.nio.file.Files.writeString(java.nio.file.Path.of("D:/5/debug-a1aecd.log"), json,
                    java.nio.charset.StandardCharsets.UTF_8,
                    java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
        } catch (Throwable ignored) {
        }
        // #endregion
        return deleted && sl != null && VS2ReflectionHelper.getShipById(sl, shipId) == null;
    }

    /**
     * 战后回收：优先 discard 回池；失败则卸标记并从 persistent 移除。
     */
    public static void release(long shipId) {
        ensure();
        if (!present || shipId <= 0) return;
        try {
            Object manager = managerField.get(null);
            if (manager == null) return;
            try {
                discard.invoke(manager, shipId);
                RadarAddonMod.LOGGER.info("[ArenaAI] discarded AI ship {} back to pool", shipId);
                return;
            } catch (Throwable t) {
                RadarAddonMod.LOGGER.warn("[ArenaAI] discard failed, fallback remove id={}: {}", shipId, t.toString());
            }
            try {
                unMarkAI.invoke(manager, shipId);
            } catch (Throwable ignored) {}
            @SuppressWarnings("unchecked")
            Map<Long, ?> persistent = (Map<Long, ?>) persistentField.get(manager);
            @SuppressWarnings("unchecked")
            Set<Long> available = (Set<Long>) availableField.get(manager);
            if (persistent != null) persistent.remove(shipId);
            if (available != null) available.remove(shipId);
        } catch (Throwable t) {
            RadarAddonMod.LOGGER.warn("[ArenaAI] release failed id={}: {}", shipId, t.toString());
        }
    }

    private static void fail(String[] errOut, String msg) {
        if (errOut != null && errOut.length > 0) errOut[0] = msg;
    }

    private static Object makeKey(String fullKey) throws Exception {
        String[] parts = ArenaAiCatalog.splitKey(fullKey);
        if (parts[0].isEmpty() || parts[1].isEmpty()) return null;
        return keyCtor.newInstance(parts[0], parts[1]);
    }
}
