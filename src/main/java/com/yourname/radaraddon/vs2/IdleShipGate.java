package com.yourname.radaraddon.vs2;

import com.yourname.radaraddon.RadarAddonMod;
import java.lang.reflect.Field;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Server owns decisions. Workers can only invalidate an idle proof and request a wake. */
final class IdleShipGate {
    private static final Map<Long, IdleProof> proof = new ConcurrentHashMap<>();
    private static final Set<Long> touched = ConcurrentHashMap.newKeySet();
    private static final Map<Long, ServerLevel> sleepers = new ConcurrentHashMap<>();
    private static Field links;
    private static boolean warned;
    private static int sleeps, wakes, blocked;
    private static volatile boolean release;
    private IdleShipGate() {}

    static boolean tracking() { return ShipQosManager.isAutoSleep() || !sleepers.isEmpty(); }

    static void activity(long id) {
        if (id <= 0) return;
        if (proof.remove(id) != null) touched.add(id);
    }

    static boolean interrupted(long id) { return touched.contains(id); }

    static void disabled() {
        release = true;
        proof.clear();
        touched.clear();
    }

    static void slept(long id, ServerLevel level) {
        sleepers.put(id, level);
        proof.remove(id);
        sleeps++;
    }

    static void woke(long id) {
        if (sleepers.remove(id) != null) wakes++;
        proof.remove(id);
    }

    static void clear() {
        sleepers.clear();
        proof.clear();
        touched.clear();
        sleeps = wakes = blocked = 0;
        warned = release = false;
    }

    static String counts(MinecraftServer server) {
        int active = 0, standby = 0, parked = 0, frozen = 0, sleeping = 0;
        for (ServerLevel level : server.getAllLevels()) {
            for (Object ship : VsPhysics.loadedShips(level)) {
                long id = VsPhysics.shipId(ship);
                if (sleepers.containsKey(id)) sleeping++;
                else if (VsPhysics.isStaticNow(ship)) frozen++;
                else if (!VsPhysics.stationaryForSleep(ship) || ShipQosManager.isOccupied(level, ship)) active++;
                else if (ShipQosManager.nearestPlayerDist(level, ship, VsPhysics.worldPos(ship)) <= 72) standby++;
                else parked++;
            }
        }
        return "已加载 · 活动 " + active + " · 待命 " + standby + " · 远停 " + parked
                + " · 休眠 " + sleeping + " · 其他静态 " + frozen;
    }

    static String status() {
        return "自动休眠 " + (ShipQosManager.isAutoSleep() ? "开" : "关")
                + " · 候选 " + proof.size() + " · 已休眠 " + sleepers.size()
                + " · 上次保护 " + blocked + " · 累计休眠/唤醒 " + sleeps + "/" + wakes
                + (warned ? " · 约束表读取异常，暂停新休眠" : "");
    }

    static Map<?, ?> constraints(ServerLevel level) {
        try {
            Object world = VS2ShipOps.getShipObjectWorld(level);
            if (world == null) return null;
            if (links == null || !links.getDeclaringClass().isInstance(world)) {
                var field = world.getClass().getDeclaredField("shipIdToConstraints");
                field.setAccessible(true);
                links = field;
            }
            return (Map<?, ?>) links.get(world);
        } catch (ReflectiveOperationException | RuntimeException failure) {
            if (!warned) RadarAddonMod.LOGGER.warn("[vsphys] Cannot verify constraint membership; skipping sleep", failure);
            warned = true;
            return null;
        }
    }

    static boolean independent(ServerLevel level, Object ship, long id, Map<?, ?> attached) {
        if (attached == null || ship == null
                || !VsPhysics.isShipInDimension(level, ship) || KinematicShipVelocity.has(id)
                || VsPhysics.testFlightActive(id) || VsPhysics.cruiseStepsPerSecond(ship) >= 0
                || ShipQosManager.isAiNamedShip(ship) || DeckRegistry.linked(id)
                || TetherRegistry.active(id, System.nanoTime()) || !TetherRegistry.links(id).isEmpty()
                || !ShipQosManager.mayClearStatic(id)) return false;
        Object constraints = attached.get(id);
        if (constraints != null && (!(constraints instanceof Collection<?> set) || !set.isEmpty())) return false;
        return true;
    }

    private static boolean safe(ServerLevel level, Object ship, long id, Map<?, ?> attached) {
        if (!independent(level,ship,id,attached) || !VsPhysics.stationaryForSleep(ship)) return false;
        if (!com.yourname.radaraddon.vs2.facade.ForceBus.observeLegacyApplier(ship, id)) return false;
        Vec3 pos = VsPhysics.worldPos(ship);
        return pos != null && VsPhysics.worldBounds(ship) != null && !ShipQosManager.isOccupied(level, ship)
                && ShipQosManager.nearestPlayerDist(level, ship, pos) > 72;
    }

    /** Swept bounds for approaching hulls. Sorting avoids an unconditional all-pairs check. */
    static Set<Long> contacts(List<Object> loaded) {
        return contactCounts(loaded,true).keySet();
    }

    static Map<Long,Integer> contactCounts(List<Object> loaded,boolean swept) {
        var boxes = new ArrayList<Map.Entry<Long,AABB>>(loaded.size());
        for (Object ship : loaded) {
            var box = VsPhysics.worldBounds(ship);
            if (box == null) continue;
            if(swept) box=box.expandTowards(VsPhysics.linearVelocity(ship).scale(0.6));
            boxes.add(Map.entry(VsPhysics.shipId(ship), box.inflate(0.5)));
        }
        boxes.sort(Comparator.comparingDouble(e -> e.getValue().minX));
        var nearby = new HashMap<Long,Integer>();
        for (int i = 0; i < boxes.size(); i++) {
            var a = boxes.get(i);
            for (int j = i + 1; j < boxes.size(); j++) {
                var b = boxes.get(j);
                if (b.getValue().minX > a.getValue().maxX) break;
                if (a.getValue().intersects(b.getValue())) {
                    nearby.merge(a.getKey(),1,Integer::sum);
                    nearby.merge(b.getKey(),1,Integer::sum);
                }
            }
        }
        return nearby;
    }

    static void releaseDisabled() {
        if (release) {
            for (var id : List.copyOf(sleepers.keySet())) ShipQosManager.unfreezeShip(sleepers.get(id), id);
            release = !sleepers.isEmpty();
        }
    }

    static void tick(MinecraftServer server) {
        releaseDisabled();
        int tick = server.getTickCount();
        boolean survey = tick % 20 == 0 && ShipQosManager.isAutoSleep()
                && (!PhysScoreRunner.busy() || PhysScoreRunner.optsAllowed());
        if (!survey && tick % 20 == 0) proof.clear();
        if (!survey && (sleepers.isEmpty() || tick % 4 != 0)) return;
        Set<Long> seen = new HashSet<>();
        if (survey) blocked = 0;
        for (ServerLevel level : server.getAllLevels()) {
            if (!VsPhysics.isLiveLevel(level) || (!survey && !sleepers.containsValue(level))) continue;
            var loaded = VsPhysics.loadedShips(level);
            if (loaded.isEmpty()) continue;
            var attached = constraints(level);
            var nearby = contacts(loaded);
            for (Object ship : loaded) {
                long id = VsPhysics.shipId(ship);
                if (id <= 0) continue;
                seen.add(id);
                boolean asleep = sleepers.containsKey(id);
                if (!survey && !asleep) continue;
                boolean eligible = !nearby.contains(id) && !touched.remove(id)
                        && safe(level, ship, id, attached);
                if (asleep) {
                    if (!eligible || !VsPhysics.isStaticNow(ship)) ShipQosManager.unfreezeShip(level, id);
                } else if (!eligible || VsPhysics.isStaticNow(ship)) {
                    proof.remove(id);
                    blocked++;
                } else {
                    Vec3 p = VsPhysics.worldPos(ship);
                    if (p == null) { proof.remove(id); continue; }
                    proof.compute(id, (k, old) -> IdleProof.sample(old, tick, p.x, p.y, p.z));
                }
            }
        }
        if (survey) {
            proof.keySet().retainAll(seen);
            touched.retainAll(seen);
        }
        // Unloaded ships must not keep a transient static flag in saved ship data.
        for (long id : List.copyOf(sleepers.keySet())) {
            if (!seen.contains(id)) {
                ServerLevel owner = sleepers.get(id);
                if (!ShipQosManager.unfreezeShip(owner, id) && !ShipQosManager.isFrozen(id)) woke(id);
            }
        }
    }

    static boolean candidate(long id) { return proof.containsKey(id); }

    static boolean ready(ServerLevel level, long id, long delay) {
        IdleProof state = proof.get(id);
        return ShipQosManager.isAutoSleep() && state != null && state.ready(level.getServer().getTickCount(), delay) && !touched.contains(id);
    }

    static boolean eligibleNow(ServerLevel level, long id) {
        Object ship = VsPhysics.loadedShipById(level, id);
        return ship != null && !sleepers.containsKey(id) && !VsPhysics.isStaticNow(ship)
                && safe(level, ship, id, constraints(level)) && !touched.contains(id);
    }
}
