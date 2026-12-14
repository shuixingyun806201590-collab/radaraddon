package com.yourname.radaraddon.vs2;

import it.unimi.dsi.fastutil.ints.IntList;
import java.lang.reflect.Field;
import java.util.*;
import org.valkyrienskies.physics_api.PhysicsBodyReference;

/** Writes occur on the VS owner thread and world jobs, never in the substep loop.
 * A published window is read by every dimension without the first reader consuming it. */
public final class PhysicsIslandTelemetry {
    private static final Map<Object, IslandWorldWindow> worlds = new WeakHashMap<>();
    private static int serial;
    private static Field islandWorld, bodyWorld, islandId, elapsed, bodies;
    private static volatile PhysicsIslandSnap published = PhysicsIslandSnap.ZERO;
    private static volatile Set<Long> hot = Set.of();
    private static volatile List<IslandCost> details = List.of();
    private static volatile int frames;
    private static volatile boolean enabled;
    private static volatile boolean detailed;
    private PhysicsIslandTelemetry() {}

    private static Field field(Object instance, String name) throws ReflectiveOperationException {
        Field f = instance.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    private static IslandWorldWindow window(Object world) {
        return worlds.computeIfAbsent(world, ignored -> new IslandWorldWindow(++serial));
    }

    // Mixin 0.8.5 AP tries to parse field descriptors of this anonymous coroutine as method
    // descriptors. Resolve the two fields once, only on the exact fingerprint admitted by the plugin.
    private static volatile Field jobIsland, jobDt;
    public static int workerSteps(Object job,int base) throws ReflectiveOperationException {
        if (!enabled || (!ShipCostMeter.enabled() && !IslandScheduler.active())) return base;
        if (jobIsland==null) {
            jobDt=field(job,"f");
            jobIsland=field(job,"d");
        }
        return steps(jobIsland.get(job),base,jobDt.getDouble(job));
    }

    public static int steps(Object island, int base, double dt) throws ReflectiveOperationException {
        if (!enabled || (!ShipCostMeter.enabled() && !IslandScheduler.active())) return base;
        synchronized (worlds) {
            if (islandWorld==null) islandWorld=field(island,"krunchPhysicsWorld");
            var w=worlds.get(islandWorld.get(island));
            if (w==null) return base;
            if (bodies==null) initFields(island);
            IntList ids=(IntList)bodies.get(island);
            // Multiple dynamic bodies, an unresolved owner or a missing mapping always get full steps.
            if (ids.size()!=1) return base;
            long id=w.owners.get(ids.getInt(0));
            if (id<=0) return base;
            int n=IslandScheduler.choose(id,base,dt);
            if (ShipCostMeter.enabled()) ShipCostMeter.scheduled(id,base,n);
            return n;
        }
    }

    private static void initFields(Object island) throws ReflectiveOperationException {
        islandId = field(island, "islandId");
        elapsed = field(island, "radar$islandElapsedNs");
        bodies = field(island, "bodies");
    }

    public static void observe(Object body, long shipId) throws ReflectiveOperationException {
        observe(body, shipId, 0, 0);
    }
    public static void observe(Object body, long shipId, int forces, int torques) throws ReflectiveOperationException {
        if (!enabled) return;
        synchronized (worlds) {
            if (bodyWorld == null) bodyWorld = field(body, "physicsWorldReference");
            var w = window(bodyWorld.get(body));
            // The implementation is package-private. Call through the public VS interface.
            int id = ((PhysicsBodyReference<?>) body).getPhysicsBodyId();
            if (id >= 0 && shipId > 0) w.owners.put(id, shipId);
            w.flushes++;
            if (ShipCostMeter.enabled()) ShipCostMeter.body(shipId,(PhysicsBodyReference<?>)body,forces,torques);
        }
    }

    public static void complete(Object world, List<?> islands, long partitionNs) throws ReflectiveOperationException {
        if (!enabled) return;
        synchronized (worlds) {
            var w = window(world);
            w.preNs += partitionNs;
            w.frames++;
            long frameWork = 0;
            int count = 0;
            boolean capture = detailed && w.frames == 1;
            for (Object island : islands) {
                if (bodies == null) initFields(island);
                IntList ids = (IntList) bodies.get(island);
                if (ids.isEmpty()) continue; // Krunch returns an empty sentinel even without dynamic bodies
                long ns = elapsed.getLong(island);
                if (ns <= 0) continue;
                if (ShipCostMeter.enabled()) ShipCostMeter.island(w.number,ids.size(),w.ships(ids),ns);
                count++;
                frameWork += ns;
                w.maxBodies = Math.max(w.maxBodies, ids.size());
                if (ns > w.peakNs) {
                    w.peakNs = ns;
                    w.peakId = islandId.getInt(island);
                    w.peakShips = Set.copyOf(w.ships(ids));
                    capture = detailed;
                }
            }
            w.maxCount = Math.max(w.maxCount, count);
            w.workNs += frameWork;
            if (capture) {
                var rows = new ArrayList<IslandCost>(count);
                for (Object island : islands) {
                    IntList ids = (IntList) bodies.get(island);
                    long ns = elapsed.getLong(island);
                    if (!ids.isEmpty() && ns > 0)
                        rows.add(new IslandCost(w.number, islandId.getInt(island), ids.size(), w.ships(ids), ns, frameWork));
                }
                w.detail = rows;
            }
            w.owners.clear(); // IDs can be reused, including zero. Never retain across frames.
        }
    }

    public static void configure(boolean collect, boolean detail) {
        synchronized (worlds) {
            if (!collect && !enabled && worlds.isEmpty()) return;
            enabled = collect;
            detailed = detail;
            if (!collect) {
                worlds.clear();
                serial = frames = 0;
                published = PhysicsIslandSnap.ZERO;
                details = List.of();
                hot = Set.of();
            }
        }
    }

    /** Once every five server ticks. Totals are worker time, not elapsed server time. */
    public static void publish() {
        synchronized (worlds) {
            if (!enabled) return;
            if (ShipCostMeter.enabled()) ShipCostMeter.publish();
            int n = 0, count = 0, maxBodies = 0, flushes = 0, peakId = -1;
            long pre = 0, total = 0, peak = 0;
            Set<Long> ships = Set.of();
            List<IslandCost> rows = new ArrayList<>();
            for (var w : worlds.values()) {
                n += w.frames;
                pre += w.preNs;
                total += w.workNs;
                count += w.maxCount;
                maxBodies = Math.max(maxBodies, w.maxBodies);
                flushes += w.flushes;
                w.flushes = 0;
                if (w.peakNs > peak) {
                    peak = w.peakNs;
                    peakId = w.peakId;
                    ships = w.peakShips;
                }
                rows.addAll(w.detail);
                w.reset();
            }
            rows.sort(Comparator.comparingLong(IslandCost::nanos).reversed());
            details = List.copyOf(rows);
            hot = ships;
            frames = n;
            // A representative is not a per-ship cost estimate.
            long representative = ships.stream().mapToLong(Long::longValue).min().orElse(0);
            published = new PhysicsIslandSnap(count, pre, total, peak, peakId, representative, maxBodies, flushes);
        }
    }

    public static PhysicsIslandSnap peek() { return published; }
    public static Set<Long> hottestIslandShipIds() { return hot; }
    public static boolean isHottestIslandShip(long id) { return hot.contains(id); }
    static int frames() { return frames; }
    static List<IslandCost> details() { return details; }
}
