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
    private static final Map<Long, Object> handles = new HashMap<>();
    private static final Map<Long, IdleProof> farProof = new ConcurrentHashMap<>();
    private static final IdleIslands islands = new IdleIslands();
    private static Field links, edges;
    private static boolean warned;
    private static int sleeps, wakes, blocked;
    private static volatile boolean release;
    private IdleShipGate() {}

    static boolean tracking() { return ShipQosManager.isAutoSleep() || DockAnchor.monitoring() || !sleepers.isEmpty(); }

    static void activity(long id) {
        if (id <= 0) return;
        DockAnchor.activity(id);
        boolean active = proof.remove(id) != null;
        if (farProof.remove(id) != null || active || sleeping(id)) touched.add(id);
    }

    static boolean interrupted(long id) { return touched.contains(id); }

    static void disabled() {
        release = true;
        proof.clear();
        farProof.clear();
        touched.clear();
    }

    static boolean hasSleepers() { return !sleepers.isEmpty(); }
    static boolean sleeping(long id) { return sleepers.containsKey(id); }
    static boolean inIsland(long id) { return islands.members(id) != null; }
    static Object lastHandle(long id) { return handles.get(id); }

    static boolean wakeGroup(ServerLevel level, long id) {
        if (!inIsland(id)) return ShipQosManager.unfreezeOne(level, id);
        boolean complete = islands.wake(id, member -> {
            if (sleeping(member) && !ShipQosManager.unfreezeOne(level, member)) touched.add(member);
            return !sleeping(member);
        });
        if (complete) DockAnchor.released(id);
        return complete;
    }

    static void releaseForTransition(long id) {
        ServerLevel owner = sleepers.get(id);
        if (owner != null && owner.getServer().isSameThread()) wakeGroup(owner, id);
    }

    static void slept(long id, ServerLevel level, Object ship) {
        handles.put(id, ship);
        farProof.remove(id);
        sleepers.put(id, level);
        proof.remove(id);
        sleeps++;
    }

    static void woke(long id) {
        handles.remove(id);
        farProof.remove(id);
        if (sleepers.remove(id) != null) wakes++;
        proof.remove(id);
    }

    static void clear() {
        sleepers.clear();
        handles.clear();
        islands.clear();
        DockAnchor.clear();
        proof.clear();
        farProof.clear();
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
                + " · 候选 " + (proof.size() + farProof.size()) + " · 已休眠 " + sleepers.size()
                + " · 上次保护 " + blocked + " · 累计休眠/唤醒 " + sleeps + "/" + wakes
                + (warned ? " · 约束表读取异常，暂停新休眠" : "");
    }

    static Map<?, ?> constraints(ServerLevel level) {
        try {
            Object world = VsPhysics.constraintWorld(level);
            if (world == null) return null;
            if (links == null || !links.getDeclaringClass().isInstance(world)) {
                var field = world.getClass().getDeclaredField("shipIdToConstraints");
                field.setAccessible(true);
                links = field;
            }
            return (Map<?, ?>) links.get(world);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            if (!warned) RadarAddonMod.LOGGER.warn("[vsphys] Cannot verify constraint membership; skipping sleep", failure);
            warned = true;
            return null;
        }
    }

    static boolean independent(ServerLevel level, Object ship, long id, Map<?, ?> attached) {
        if (attached == null || !available(level, ship, id)) return false;
        Object keys = attached.get(id);
        return keys == null || keys instanceof Collection<?> set && set.isEmpty();
    }

    static boolean available(ServerLevel level, Object ship, long id) {
        return ship != null && VsPhysics.isShipInDimension(level, ship) && !KinematicShipVelocity.has(id)
                && !VsPhysics.testFlightActive(id) && VsPhysics.cruiseStepsPerSecond(ship) < 0
                && !ShipQosManager.isAiNamedShip(ship) && !DeckRegistry.linked(id)
                && !TetherRegistry.active(id, System.nanoTime()) && TetherRegistry.links(id).isEmpty()
                && ShipQosManager.mayClearStatic(id);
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
        return contactCounts(loaded, swept, Map.of());
    }

    private static Map<Long,Integer> contactCounts(List<Object> loaded, boolean swept, Map<Long,Set<Long>> groups) {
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
                    Set<Long> island = groups.get(a.getKey());
                    if (island != null && island.contains(b.getKey())) continue;
                    nearby.merge(a.getKey(),1,Integer::sum);
                    nearby.merge(b.getKey(),1,Integer::sum);
                }
            }
        }
        return nearby;
    }

    static void releaseAll() {
        for (long id : List.copyOf(sleepers.keySet())) releaseForTransition(id);
    }

    static void releaseDisabled() {
        if (release) {
            release = false;
            for (long id : List.copyOf(sleepers.keySet())) if (!DockAnchor.anchored(id)) {
                releaseForTransition(id);
                if (sleeping(id)) release = true;
            }
        }
    }

    static void tick(MinecraftServer server) {
        releaseDisabled();
        int tick = server.getTickCount();
        boolean survey = tick % 20 == 0 && ShipQosManager.isAutoSleep()
                && (!PhysScoreRunner.busy() || PhysScoreRunner.optsAllowed());
        if (!survey && tick % 20 == 0) {
            proof.clear();
            farProof.clear();
        }
        boolean dock = DockAnchor.begin(tick) && (!PhysScoreRunner.busy() || PhysScoreRunner.optsAllowed());
        if (!survey && !dock && (sleepers.isEmpty() || tick % 4 != 0)) return;
        Set<Long> seen = new HashSet<>();
        if (survey) blocked = 0;
        for (ServerLevel level : server.getAllLevels()) {
            if (!VsPhysics.isLiveLevel(level) || (!survey && !dock && !sleepers.containsValue(level))) continue;
            var loaded = VsPhysics.loadedShips(level);
            if (loaded.isEmpty()) continue;
            if (dock && !survey && !sleepers.containsValue(level) && loaded.stream().noneMatch(ship ->
                    GiantVoxels.large(VsPhysics.worldBounds(ship),VSPhysicsSoftTuner.options.dockAnchorMinBox))) continue;
            var attached = constraints(level);
            var byId = new HashMap<Long,Object>();
            for (Object ship : loaded) byId.put(VsPhysics.shipId(ship), ship);
            Map<Long,Set<Long>> groups = groups(level, byId.keySet(), attached, survey || dock);
            var nearby = contactCounts(loaded, true, groups).keySet();
            Set<Long> checked = new HashSet<>();
            for (Object ship : loaded) {
                long id = VsPhysics.shipId(ship);
                if (id <= 0) continue;
                seen.add(id);
                boolean asleep = sleepers.containsKey(id);
                if (checked.contains(id) || (!survey && !dock && !asleep)) continue;
                Set<Long> group = groups.get(id);
                if (inIsland(id) && !islands.members(id).equals(group)) {
                    wakeGroup(level, id);
                    continue;
                }
                if (group != null && (dock || DockAnchor.anchored(id))
                        && DockAnchor.check(level,group,byId,nearby,islands,dock)) {
                    checked.addAll(group);
                    for (long member : group) { proof.remove(member); farProof.remove(member); }
                    continue;
                }
                if (!survey && !asleep) continue;
                if (group != null && (asleep ? inIsland(id) : group.size() > 1 || farEnough(level, ship, false))) {
                    checked.addAll(group);
                    for (long member : group) proof.remove(member);
                    surveyGroup(level, group, byId, nearby, tick, survey);
                    continue;
                }
                farProof.remove(id);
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
            farProof.keySet().retainAll(seen);
            touched.retainAll(seen);
        }
        // Unloaded ships must not keep a transient static flag in saved ship data.
        for (long id : List.copyOf(sleepers.keySet())) {
            if (!seen.contains(id)) releaseForTransition(id);
        }
    }

    private static Map<Long,Set<Long>> groups(ServerLevel level, Set<Long> loaded, Map<?,?> attached, boolean survey) {
        if (attached == null) return Map.of();
        Map<Long,Set<Long>> result = new HashMap<>();
        try {
            Object world = VsPhysics.constraintWorld(level);
            if (edges == null || !edges.getDeclaringClass().isInstance(world)) {
                edges = world.getClass().getDeclaredField("constraints");
                edges.setAccessible(true);
            }
            var constraints = (Map<?,?>) edges.get(world);
            for (long id : loaded) {
                if (result.containsKey(id) || (!survey && !inIsland(id))) continue;
                Set<Long> group = IdleIslands.collect(id, loaded, attached, (key, member) -> {
                    if (!(constraints.get(key) instanceof org.valkyrienskies.core.apigame.constraints.VSConstraint edge)) return -1;
                    if (edge.getShipId0() == member) return edge.getShipId1();
                    return edge.getShipId1() == member ? edge.getShipId0() : -1;
                });
                for (long member : group) result.put(member, group);
            }
            return result;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            if (!warned) RadarAddonMod.LOGGER.warn("[vsphys] Cannot verify constraint endpoints", failure);
            warned = true;
            return Map.of();
        }
    }

    private static boolean farEnough(ServerLevel level, Object ship, boolean asleep) {
        return IdleProof.farEnough(ShipQosManager.nearestPlayerDist(level, ship, VsPhysics.worldPos(ship)), asleep,
                VSPhysicsSoftTuner.farShipSleepDist, VSPhysicsSoftTuner.farShipWakeDist);
    }

    private static void surveyGroup(ServerLevel level, Set<Long> group, Map<Long,Object> ships,
                                    Set<Long> nearby, int tick, boolean survey) {
        long first = group.iterator().next();
        boolean asleep = inIsland(first);
        boolean eligible = true;
        for (long id : group) {
            Object ship = ships.get(id);
            if (touched.remove(id) || nearby.contains(id) || sleeping(id) != asleep
                    || asleep && !group.equals(islands.members(id))
                    || VsPhysics.isStaticNow(ship) != asleep || !available(level, ship, id)
                    || !farEnough(level, ship, asleep) || ShipQosManager.isOccupied(level, ship)
                    || VsPhysics.worldBounds(ship) == null || !VsPhysics.stationaryForSleep(ship, true)
                    || !com.yourname.radaraddon.vs2.facade.ForceBus.observeLegacyApplier(ship, id)) {
                eligible = false;
                break;
            }
        }
        if (!eligible) {
            blocked += group.size();
            for (long id : group) {
                farProof.remove(id);
                if (sleeping(id)) wakeGroup(level, id);
            }
            return;
        }
        if (asleep || !survey) return;
        for (long id : group) {
            Vec3 pos = VsPhysics.worldPos(ships.get(id));
            farProof.compute(id, (k, old) -> pos == null ? null : IdleProof.sample(old, tick, pos.x, pos.y, pos.z, true));
        }
        long delay = PhysicsLoadGovernor.idleTicksRequired(ShipQosManager.Life.FAR);
        islands.sleep(group, id -> {
            IdleProof state = farProof.get(id);
            return state != null && state.ready(tick, delay) && !interrupted(id);
        }, id -> ShipQosManager.freezeFar(level, ships.get(id), id), id -> ShipQosManager.unfreezeOne(level, id));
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
