package com.yourname.radaraddon.vs2;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;

/** A contact proof belongs to one exact constraint component. Only the server commits transitions. */
final class DockAnchor {
    private static final boolean OFF = Boolean.getBoolean("radaraddon.disableDockAntiChatter");
    private static final Map<Long,DockAnchor> watch = new ConcurrentHashMap<>();
    private static final Map<Long,Integer> cooldown = new HashMap<>();
    private static int now, current, sleeps, wakes, lastCandidate;
    private static boolean stressed;
    private static String reason = "-";
    private final Set<Long> group;
    private volatile boolean input;
    private boolean anchored;
    private int last, held;

    DockAnchor(Set<Long> ids) { group = ids; }

    static boolean enabled() { return !OFF && VSPhysicsSoftTuner.options.giantDockAntiChatter; }
    static boolean pressure(double tps, double peak, double warnTps, double warnMs) {
        return tps >= 0 && tps < warnTps || peak >= warnMs;
    }
    static boolean slow(double speedSq, double omegaSq) {
        return speedSq >= 0 && speedSq <= .08*.08 && omegaSq >= 0 && omegaSq <= .03*.03;
    }
    static void advance(int tick) {
        now = tick;
        if (tick%20 == 0) {
            cooldown.values().removeIf(until -> tick >= until);
            watch.values().removeIf(a -> !a.anchored && tick-a.last > 20);
        }
    }

    static boolean begin(int tick) {
        advance(tick);
        boolean high = enabled() && pressure(PhysicsLoadGovernor.lastPhysTps(),PhysicsLoadGovernor.lastIslandPeakMs(),
                VSPhysicsSoftTuner.warnPhysTps(),VSPhysicsSoftTuner.warnIslandMs());
        // Keep a continuous proof only while a real candidate exists. Do not build an idle graph at 20 Hz.
        boolean scan = high && (!stressed || tick%10 == 0 || tick == lastCandidate+1);
        stressed = high;
        return scan;
    }
    static boolean watching(long id) { return watch.containsKey(id); }
    static boolean monitoring() { return !watch.isEmpty(); }
    static boolean anchored(long id) {
        var a = watch.get(id);
        return a != null && a.anchored;
    }
    static void activity(long id) {
        var a = watch.get(id);
        if (a != null) a.input = true;
    }

    static void released(long id) {
        var a = watch.get(id);
        if (a == null || !a.anchored) return;
        a.anchored = false;
        current--;
        wakes++;
        reason = a.input ? "activity" : "transition";
        for (long member : a.group) {
            watch.remove(member,a);
            cooldown.put(member,now + VSPhysicsSoftTuner.options.dockAnchorCooldownTicks);
        }
    }

    boolean ready(int tick, int hold, int until) {
        if (input || tick < until || tick != last+1) held = 0;
        last = tick;
        if (input || tick < until) { input = false; return false; }
        return ++held >= hold;
    }

    boolean commit(IdleIslands islands, java.util.function.LongPredicate freeze,
                   java.util.function.LongPredicate undo, String cause) {
        if (!islands.sleep(group, id -> !input, id -> !input && freeze.test(id),undo)) return false;
        for (long member : group) watch.put(member,this);
        anchored = true;
        current++;
        sleeps++;
        reason = cause;
        return true;
    }

    static int cooldownUntil(long id) { return cooldown.getOrDefault(id,0); }

    private static boolean bottom(ServerLevel level, AABB b) {
        var pos = new BlockPos.MutableBlockPos();
        for (int i=0;i<3;i++) for (int j=0;j<3;j++) {
            pos.set(b.minX+b.getXsize()*(.05+.45*i),b.minY-.3,b.minZ+b.getZsize()*(.05+.45*j));
            var chunk = level.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4);
            if (chunk == null) continue;
            var block = chunk.getBlockState(pos);
            if (block.getFluidState().isEmpty() && block.isCollisionShapeFullBlock(
                    net.minecraft.world.level.EmptyBlockGetter.INSTANCE,pos)) return true;
        }
        return false;
    }

    static boolean check(ServerLevel level, Set<Long> group, Map<Long,Object> ships,
                         Set<Long> nearby, IdleIslands islands, boolean pressure) {
        long first = group.iterator().next();
        var a = watch.get(first);
        if (a != null && a.anchored) {
            boolean valid = enabled() && !a.input && group.equals(a.group);
            for (long id : group) valid &= IdleShipGate.available(level,ships.get(id),id) && VsPhysics.isStaticNow(ships.get(id));
            if (!valid) IdleShipGate.wakeGroup(level,first);
            return true;
        }
        if (!pressure || IdleShipGate.sleeping(first)) return false;
        var cfg = VSPhysicsSoftTuner.options;
        boolean giant = false, contact = false, alongside = false;
        int until = 0;
        for (long id : group) {
            Object ship = ships.get(id);
            if (!(ship instanceof org.valkyrienskies.core.api.ships.Ship live) || VsPhysics.isStaticNow(ship)
                    || !slow(live.getVelocity().lengthSquared(),live.getOmega().lengthSquared())) return false;
            var box = VsPhysics.worldBounds(ship);
            if (GiantVoxels.large(box,cfg.dockAnchorMinBox)
                    && ShipQosManager.nearestPlayerDist(level,ship,VsPhysics.worldPos(ship)) <= VSPhysicsSoftTuner.farShipSleepDist) {
                giant = true;
                contact |= bottom(level,box);
            }
            until = Math.max(until,cooldownUntil(id));
            alongside |= nearby.contains(id);
        }
        if (!giant || !(contact || alongside)) return false;
        for (long id : group) {
            Object ship = ships.get(id);
            if (!IdleShipGate.available(level,ship,id)
                    || !com.yourname.radaraddon.vs2.facade.ForceBus.observeLegacyApplier(ship,id)) return false;
        }
        if (a == null || !group.equals(a.group)) {
            a = new DockAnchor(group);
            for (long id : group) watch.put(id,a);
        }
        lastCandidate = now;
        if (a.ready(now,cfg.dockAnchorHoldTicks,until)) {
            if (a.commit(islands,id -> ShipQosManager.freezeFar(level,ships.get(id),id),
                    id -> ShipQosManager.unfreezeOne(level,id),alongside ? "contact" : "bottom")
                    && a.input) IdleShipGate.wakeGroup(level,first);
        }
        return true;
    }

    static String status() {
        return "dock=" + enabled() + " islands=" + current + " anchored=" + sleeps + " wakes=" + wakes + " last=" + reason;
    }
    static void clear() {
        watch.clear(); cooldown.clear();
        current = wakes = sleeps = now = lastCandidate = 0;
        stressed = false;
        reason = "-";
    }
}
