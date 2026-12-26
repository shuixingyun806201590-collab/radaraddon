package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundConfig;
import com.yourname.radaraddon.dhground.DhGroundObjectChunk;
import com.yourname.radaraddon.dhground.DhGroundMemoryGuard;
import java.util.Map;
import java.util.Set;
import net.minecraft.world.phys.Vec3;

/** R1b/R1c: range hysteresis cannot demote resident truth or discard GPU-only deferred work.
 * Uses production lifecycle/geometry and the existing explicit GL/network/model boundaries.
 * No calls to the new wake helper or admission helper: the same tests compile against candidate D.
 */
public final class BoundaryWakeChecks {
    private static final Class<?> R = RetirementV2Checks.class, C = DhGroundObjectClient.class, L = DhGroundObjectCoarse.class;
    private static int checks;
    private static void check(boolean ok, String reason) { checks++; if (!ok) throw new AssertionError(reason); }
    private static Object fixture(String name, Class<?>[] types, Object... values) throws Exception {
        return LifecycleV2Checks.invoke(R, name, types, values);
    }
    private static <T> T get(Class<?> type, String name) throws Exception { return LifecycleV2Checks.get(type, name); }
    private static void reset() throws Exception { fixture("reset", new Class[]{}); }
    private static void accept(DhGroundObjectChunk chunk, boolean server) throws Exception {
        fixture("accept", new Class[]{DhGroundObjectChunk.class, boolean.class}, chunk, server);
    }
    private static void fine(long group) throws Exception {
        fixture("finishFine", new Class[]{DhGroundObjectBuilt.class}, fixture("buildFine", new Class[]{long.class}, group));
    }
    private static void coarse(long page) throws Exception {
        fixture("finishCoarse", new Class[]{DhGroundObjectBuilt.class}, fixture("buildCoarse", new Class[]{long.class}, page));
    }
    private static void evict(int x, int z) throws Exception { fixture("evictCpu", new Class[]{int.class, int.class}, x, z); }
    private static int owner(Vec3 at) {
        int count = DhGroundObjectClient.prepareCoverage(at);
        int[] boxes = new int[count * 3]; DhGroundObjectClient.copyCoverage(boxes, 0);
        DhGroundDhCoverageAtlas atlas = new DhGroundDhCoverageAtlas();
        atlas.update(boxes, count, 4096, 0, 0, DhGroundObjectClient.fineCoverageCount(), DhGroundObjectCoarse.surfaceCoverage());
        return atlas.owners(0, 0);
    }
    private static void range(long revision, boolean server, boolean allowed) throws Exception {
        reset(); accept(LifecycleV2Checks.flat(0, 0, 20), true); fine(0); coarse(0);
        Map<Long, DhGroundObjectLive> live = get(C, "LIVE"), parents = get(L, "LIVE");
        DhGroundObjectLive parent = parents.get(0L), oldFine = live.remove(0L);
        check(DhGroundObjectCoarse.committedReplacement(0, oldFine.proof, Vec3.ZERO), "fixture retires fine only with real committed parent proof");
        LifecycleV2Checks.invoke(C, "retire", new Class[]{DhGroundObjectLive.class}, oldFine);
        evict(0, 0);
        Map<Long, DhGroundObjectCoarseChunk> cpu = get(L, "CACHE"); DhGroundObjectCoarseChunk removed = cpu.remove(0L);
        ((Set<Long>) get(L, "EXPANDED")).remove(0L);
        long bytes = get(L, "cpuBytes"); LifecycleV2Checks.set(L, "cpuBytes", bytes - removed.bytes);
        Vec3 outside = new Vec3(-DhGroundConfig.meshObjectsRadius() - 1, 0, 0);
        LifecycleV2Checks.tick(outside);
        check(parents.get(0L) == parent && !DhGroundObjectCoarse.committedReplacement(0, oldFine.proof, outside),
                "out-of-draw resident parent cannot serve as an immediate retirement replacement");
        accept(LifecycleV2Checks.flat(0, 0, revision), server); fine(0);
        DhGroundObjectLive admitted = live.get(0L);
        Vec3 inside = new Vec3(-DhGroundConfig.meshObjectsRadius() + 1, 0, 0);
        LifecycleV2Checks.tick(inside);
        int owners = owner(inside);
        boolean supersedes = admitted != null && admitted.proof.replaces(parent.proof, 0);
        System.out.println("RANGE_REENTRY source=" + (server ? "server" : "DH") + " revision=" + revision
                + " admitted=" + (admitted != null) + " owners=" + owners + " supersedesParent=" + supersedes);
        check(parents.get(0L) == parent, "hysteresis keeps the same committed server parent resident");
        check(allowed ? admitted != null && supersedes && (owners & 4) != 0 : admitted == null && (owners & 4) == 0 && (owners & 8) != 0,
                "draw-radius crossing cannot admit stale fine over resident truth; newer authoritative fine still works");
        DhGroundObjectClient.forget();
    }
    private static void wake(String event) throws Exception {
        reset();
        long other = DhGroundObjectChunk.key(1, 0);
        if (event.equals("shrink")) {
            DhGroundObjectChunk water = (DhGroundObjectChunk) fixture("water", new Class[]{int.class, int.class, long.class}, 4, 0, 20L);
            accept(water, true); fine(other);
        }
        accept(LifecycleV2Checks.flat(0, 0, 20), true); fine(0);
        Map<Long, DhGroundObjectLive> live = get(C, "LIVE"); DhGroundObjectLive before = live.get(0L);
        evict(0, 0); fine(0);
        Set<Long> waiting = get(C, "WAITING_ROOM"), dirty = get(C, "DIRTY");
        check(waiting.contains(0L) && live.get(0L) == before, "real LIVE-only group initially waits for its missing parent");
        if (event.equals("coverage")) {
            DhGroundDhCoverageAtlas external = new DhGroundDhCoverageAtlas();
            external.update(new int[]{1024, 0, 16}, 1, 4096, 0, 1);
            DhGroundObjectClient.priorityCoverage(external, Vec3.ZERO, 0, 8);
        } else if (event.equals("move")) {
            LifecycleV2Checks.tick(new Vec3(64, 0, 0));
        } else if (event.equals("shrink")) {
            DhGroundObjectLive larger = live.get(other);
            accept(LifecycleV2Checks.flat(4, 0, 21), true); fine(other);
            check(live.get(other) != larger && live.get(other).bytes < larger.bytes, "another real fine VBO actually released capacity");
        } else throw new IllegalArgumentException(event);
        check(dirty.contains(0L), "wake event " + event + " must schedule GPU-only work before clearing its waiting key");
        check(live.get(0L) == before, "wake event preserves old fine before a replacement is committed");
        coarse(0);
        check(dirty.contains(0L), "actual parent commit retains the scheduled LIVE-only completion after " + event);
        long deadline = System.nanoTime() + 8_000_000_000L;
        while (live.containsKey(0L) && System.nanoTime() < deadline) {
            LifecycleV2Checks.tick(Vec3.ZERO);
            for (int slot = 0; slot < 4; slot++) DhGroundObjectClient.uploadStep();
            Thread.sleep(1);
        }
        check(!live.containsKey(0L) && owner(Vec3.ZERO) == 8, "parent-backed completion makes progress without new packets after " + event);
        System.out.println("LIVE_ONLY_WAKE event=" + event + " completed=true owners=8 noNewPackets=true");
        DhGroundObjectClient.forget();
    }
    private static void memoryWake() throws Exception {
        long sec = 1_000_000_000L;
        Class<?>[] signature = {long.class,long.class,long.class,long.class,long.class};
        DhGroundMemoryGuard.clear();
        reset();
        LifecycleV2Checks.invoke(DhGroundMemoryGuard.class,"publish",signature,sec,7357L,2048L,960L,1000L);
        LifecycleV2Checks.tick(Vec3.ZERO);
        accept(LifecycleV2Checks.flat(0, 0, 20), true);
        Map<Long,DhGroundObjectLive> fine = get(C,"LIVE"), coarse = get(L,"LIVE");
        Set<Long> fineDirty = get(C,"DIRTY"), coarseDirty = get(L,"DIRTY");
        Set<Long> waiting = get(C,"WAITING_ROOM"), deferred = get(L,"WAITING");
        check(fineDirty.remove(0L) && coarseDirty.remove(0L), "fixture is queued at both resolutions");
        waiting.add(0L); deferred.add(0L);
        for (int i=0; i<7; i++) {
            LifecycleV2Checks.invoke(DhGroundMemoryGuard.class,"publish",signature,2*sec+i*sec/2,7357L,20582L,960L,1000L);
            LifecycleV2Checks.tick(Vec3.ZERO);
            if (i<6) check(DhGroundMemoryGuard.critical() && waiting.contains(0L) && deferred.contains(0L),
                    "real OS pressure must hold deferred work throughout recovery hysteresis");
        }
        check(DhGroundMemoryGuard.pressure()==1 && waiting.isEmpty() && deferred.isEmpty(),
                "the 2->1 transition alone must requeue both resolutions");
        LifecycleV2Checks.pumpUntil(() -> fine.containsKey(0L) && coarse.containsKey(0L));
        check(fine.get(0L).bytes > 0 && coarse.get(0L).bytes > 0, "both resolutions uploaded resident geometry");
        System.out.println("MEMORY_WAKE recovered=1 camera=stationary newPackets=0 fineBytes="+fine.get(0L).bytes
                +" coarseBytes="+coarse.get(0L).bytes);
        DhGroundObjectClient.forget();
        DhGroundMemoryGuard.clear();
    }
    public static void main(String[] args) throws Exception {
        String selected = args.length == 0 ? "all" : args[0];
        if (selected.equals("all") || selected.equals("range")) {
            range(9000, false, false); range(19, true, false); range(21, true, true);
        }
        for (String event : new String[]{"coverage", "move", "shrink"})
            if (selected.equals("all") || selected.equals(event)) wake(event);
        if (selected.equals("all") || selected.equals("memory")) memoryWake();
        System.out.println("BoundaryWakeChecks PASS " + checks + " assertions scenarios=range-source/revision/coverage/move/shrink; production lifecycle and explicit GL boundary");
    }
}
