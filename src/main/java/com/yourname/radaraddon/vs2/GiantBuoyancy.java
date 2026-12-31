package com.yourname.radaraddon.vs2;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;
import net.minecraft.server.MinecraftServer;
import org.valkyrienskies.core.api.ships.PhysShip;
import org.valkyrienskies.core.api.ships.ShipForcesInducer;
import org.valkyrienskies.core.impl.game.ships.PhysShipImpl;

/** Server publishes eligibility only. Each physics pipeline owns its own source slots. */
public final class GiantBuoyancy {
    private static final boolean OFF = Boolean.getBoolean("radaraddon.disableGiantBuoyancyCache");
    private static final String[] DENY = {"radaraddon","controlcraft","clockwork","taov","vmod","recoil",
            "constraint","weapon","cannon","turret","flight","engine","thrust","propeller","controller","shipcontrol"};
    private static final String[] WATER = {"buoyan","floatation","flotation","waterdrag","waterresist",
            "fluiddrag","hydrodynamic","water_drag","waterfriction"};
    private static final Set<String> degraded = ConcurrentHashMap.newKeySet();
    static final LongAdder hits = new LongAdder(), changes = new LongAdder(), samples = new LongAdder();
    private static volatile Long2ObjectOpenHashMap<GiantBuoyancy> eligible = new Long2ObjectOpenHashMap<>();
    private final IdentityHashMap<ShipForcesInducer,BuoyancySample[]> slots = new IdentityHashMap<>();
    private final Set<Class<?>> bypass = Collections.newSetFromMap(new IdentityHashMap<>());
    private volatile Thread owner;
    private volatile long resumeAfter;
    private final Object handle;
    GiantBuoyancy(Object handle) { this.handle = handle; }

    static boolean enabled() { return !OFF && VSPhysicsSoftTuner.options.giantBuoyancyCache; }

    static boolean allowed(String name, String[] allow) {
        if (allow == null) return false;
        String n = name.toLowerCase(Locale.ROOT);
        for (var s : DENY) if (n.contains(s)) return false;
        for (var s : allow) {
            if (s == null || s.isBlank() || !n.contains(s.toLowerCase(Locale.ROOT))) continue;
            for (var token : WATER) if (n.contains(token)) return true;
        }
        return false;
    }

    private static final ClassValue<Boolean> permitted = new ClassValue<>() {
        protected Boolean computeValue(Class<?> type) {
            return allowed(type.getName(),VSPhysicsSoftTuner.options.giantBuoyancyKeywords);
        }
    };

    static void publish(MinecraftServer server) {
        if (!enabled()) return;
        var cfg = VSPhysicsSoftTuner.options;
        var next = new Long2ObjectOpenHashMap<GiantBuoyancy>();
        for (var level : server.getAllLevels()) for (Object ship : VsPhysics.loadedShips(level)) {

            long id = VsPhysics.shipId(ship);
            if (VsPhysics.isStaticNow(ship) && !eligible.containsKey(id)) continue;
            if (id <= 0 || !(GiantVoxels.large(VsPhysics.worldBounds(ship),cfg.giantBuoyancyCacheMinBox)
                    || VsPhysics.inertiaMassOrNaN(ship) >= cfg.giantBuoyancyCacheMinMass)) continue;
            var old = eligible.get(id);
            next.put(id,old != null && old.handle == ship ? old : new GiantBuoyancy(ship));
        }
        eligible = next;
    }

    static void shock(long id) {
        var state = eligible.get(id);
        if (state != null) state.resumeAfter = System.nanoTime() + 500_000_000L;
    }

    // Null means that this invocation has already been replayed.
    public static ShipForcesInducer select(ShipForcesInducer source, PhysShip ship, long step, boolean lookup) {
        var map = eligible;
        if (map.isEmpty() || !(ship instanceof PhysShipImpl impl)) return source;
        var state = map.get(ship.getId());
        if (state == null || ship.isStatic() || !permitted.get(source.getClass())) return source;
        if (state.owner == null) state.claim();
        if (state.owner != Thread.currentThread() || state.direct(source.getClass())
                || state.resumeAfter != 0 && System.nanoTime()-state.resumeAfter < 0) return source;
        var pair = state.slots.get(source);
        if (pair == null) {
            if (state.slots.size() >= 32) return source;
            state.slots.put(source,pair = new BuoyancySample[2]);
        }
        int i = lookup ? 1 : 0;
        if (pair[i] == null) pair[i] = new BuoyancySample(source,state);
        var pose = impl.getPoseVel();
        var v = pose.getVel();
        var w = pose.getOmega();
        if (!(v.lengthSquared() <= 144 && w.lengthSquared() <= .09)) return source;
        return pair[i].select(ship,step,VSPhysicsSoftTuner.options.giantBuoyancyCacheStride,v,w,pose.getRot());
    }

    private synchronized void claim() {
        if (owner == null) owner = Thread.currentThread();
    }

    boolean direct(Class<?> type) { return bypass.contains(type); }

    void bypass(Class<?> type, long id, String why) {
        if (bypass.add(type)) {
            degraded.add(type.getName());
            System.getLogger("radaraddon").log(System.Logger.Level.WARNING,
                    "[vsphys] direct force path " + id + " " + type.getName() + " " + why);
        }
    }

    static String status() {
        long hit = hits.sum(), total = hit + samples.sum();
        return "buoyancy=" + enabled() + " ships=" + eligible.size() + " hit=" + hit + "/" + total
                + " refresh=" + changes.sum() + " direct=" + degraded;
    }

    static void clear() {
        eligible = new Long2ObjectOpenHashMap<>();
        degraded.clear();
        samples.reset(); hits.reset(); changes.reset();
    }
}
