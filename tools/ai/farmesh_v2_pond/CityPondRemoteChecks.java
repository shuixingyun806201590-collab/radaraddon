package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.city.*;
import com.yourname.radaraddon.dhground.DhGroundObjectPrepareBackend;
import com.yourname.radaraddon.dhground.DhGroundObjectPrepareQueue;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import net.minecraft.SharedConstants;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;

/** Real component/fill/intent/dependency/prepare-queue behavior. Chunk completion is an explicit asynchronous boundary. */
public final class CityPondRemoteChecks {
    static int assertions;
    static void check(boolean value, String what) { assertions++; if (!value) throw new AssertionError(what); }
    static CityPondPos pos(int x, int y, int z) { return new CityPondPos(x, y, z); }
    static long key(int x, int z) { return (x & 0xffffffffL) | ((long)z << 32); }

    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion(); Bootstrap.bootStrap();
        BuiltInRegistries.FLUID.bindTags(Map.of(FluidTags.WATER, List.of(Fluids.WATER.builtInRegistryHolder(), Fluids.FLOWING_WATER.builtInRegistryHolder()),
                FluidTags.LAVA, List.of(Fluids.LAVA.builtInRegistryHolder(), Fluids.FLOWING_LAVA.builtInRegistryHolder())));
        crossChunkConversion(); oversizedResidency(); noProgress(); durableSequentialFill(Path.of(args[0])); ownership();
        System.out.println("POND_REMOTE_CHECKS_PASS assertions=" + assertions + " generationConcurrency=1 additionalInspectionCap=4 sequentialFillCap=1");
        System.out.println("Production CityPondSafety/Dependencies/IntentStore/Fill + actual PrepareQueue. Official MC BlockState/FluidState; asynchronous FULL completion is a controlled boundary, no live ServerLevel/worldgen claimed.");
    }

    private static void crossChunkConversion() {
        PondRemoteAccess access = new PondRemoteAccess(); PondRemoteWorld world = new PondRemoteWorld(access, key(-1, -1));
        for (int x = -2; x <= 1; x++) for (int z = -2; z <= 1; z++) for (int y = 63; y <= 64; y++) world.lava(x, y, z);
        access.boot(world); CityPondPos seed = pos(-1, 64, -1);
        for (int t = 0; t < 30; t++) {
            world.root(); CityPond old = CityPondSafety.inspect(world, seed);
            check(old.status() == CityPondStatus.UNLOADED && world.writes == 0, "loaded-only predecessor cannot complete the boundary pond");
            access.advance();
        }
        check(access.queue.started == 1, "old loaded-only path never silently loads a neighbor");
        world.dependencies = new CityPondDependencies<>(access);
        CityPond complete = null;
        for (int t = 0; t < 80; t++) {
            world.root(); world.dependencies.begin(world, world.current, access.tick, false);
            CityPond candidate = CityPondSafety.inspect(world, seed);
            check(world.writes == 0 && world.waters == 0, "incomplete inspection performs neither seals nor water writes");
            check(world.dependencies.refusal() == null, "three real neighbor dependencies fit the cap");
            if (candidate.status() == CityPondStatus.READY) { complete = candidate; break; }
            access.advance();
        }
        check(complete != null && complete.blocks().size() == 32, "config-one queue prepares complete negative-coordinate four-chunk pond");
        check(world.dependencies.requestedCount() == 3 && access.queue.started == 4, "only three encountered neighbors were requested");
        CityPondApplied applied = CityPondSafety.apply(world, complete);
        check(applied.watered() == 32 && applied.writes() == 64, "complete small pond converts atomically in its original budget");
        for (BlockState state : world.blocks.values()) check(state.is(Blocks.WATER), "all depths become water, no remaining lava");
        world.dependencies.release(); access.advance();
        check(access.queue.holdsReady(world, -1, -1, world.rootOwner, access.tick), "pond release does not release builder owner");
        check(access.queue.activeCount() == 1, "completed pond dependency tickets retire");
        System.out.println("PASS cross-chunk conversion, old loaded-only counterexample, three exact dependencies and owner isolation");
    }

    private static void oversizedResidency() {
        PondRemoteAccess access = new PondRemoteAccess(); PondRemoteWorld world = new PondRemoteWorld(access, key(0, 0));
        for (int x = 0; x <= 32; x++) for (int z = 0; z <= 16; z++) world.lava(x, 64, z);
        access.boot(world); world.dependencies = new CityPondDependencies<>(access);
        String refusal = null;
        for (int t = 0; t < 100; t++) {
            world.root(); world.dependencies.begin(world, world.current, access.tick, false);
            CityPond pond = CityPondSafety.inspect(world, pos(15, 64, 8));
            check(pond.status() != CityPondStatus.READY, "larger residency is never exposed as a partial ready pond");
            check(world.dependencies.requestedCount() <= 4 && world.writes == 0, "large component respects dependency cap without edits");
            refusal = world.dependencies.refusal(); if (refusal != null) break;
            access.advance();
        }
        check(refusal != null && refusal.contains("four"), "fifth additional chunk produces finite safe refusal");
        CampaignCityPonds controller = new CampaignCityPonds();
        check(controller.omitScenery(world.current, refusal, 0).ready(), "ordinary construction can continue after finite refusal");
        check(controller.skipScenery(world.current, true, false, Blocks.OAK_LOG.defaultBlockState()), "refused lava cannot receive landscape trees");
        check(!controller.skipScenery(world.current, false, false, Blocks.STONE_BRICKS.defaultBlockState()), "refused scenery does not suppress ordinary masonry");
        world.dependencies.release(); access.advance();
        check(world.writes == 0 && access.queue.activeCount() == 1, "oversized refusal releases dependencies and leaves pool untouched");
        System.out.println("PASS bounded residency fallback, zero lava writes, suppressed scenery and continued buildings");
    }

    private static void noProgress() {
        PondRemoteAccess access = new PondRemoteAccess(); PondRemoteWorld world = new PondRemoteWorld(access, key(0, 0));
        world.lava(15, 64, 8); world.lava(16, 64, 8); access.boot(world);
        world.denyNeighbors = true; world.dependencies = new CityPondDependencies<>(access);
        String refusal = null; long start = access.tick;
        for (int t = 0; t <= CityPondDependencies.WAIT_TICKS + 2; t++) {
            world.root(); world.dependencies.begin(world, world.current, access.tick, false);
            CityPondSafety.inspect(world, pos(15, 64, 8));
            refusal = world.dependencies.refusal(); if (refusal != null) break;
            access.advance();
        }
        check(refusal != null && access.tick - start == 200, "unavailable/out-of-subscription dependency cannot retry forever");
        check(world.writes == 0 && access.queue.started == 1, "timeout does not expand subscribed generation or alter lava");
        world.dependencies.release();
        System.out.println("PASS no-progress timeout without unauthorized neighboring generation");
    }

    private static void durableSequentialFill(Path directory) throws Exception {
        Files.createDirectories(directory); Path file = Files.createTempDirectory(directory, "pond-remote-").resolve("intent.bin");
        PondRemoteAccess access = new PondRemoteAccess(); PondRemoteWorld world = new PondRemoteWorld(access, key(0, 0));
        for (int x = 0; x <= 64; x++) world.lava(x, 64, 15);
        world.lava(0, 64, 16); // sixth component chunk, selected while nearby all chunks were available
        for (int x = -1; x <= 5; x++) for (int z = -1; z <= 2; z++) world.loaded.add(key(x, z));
        CityPond original = CityPondSafety.inspect(world, pos(32, 64, 15));
        check(original.status() == CityPondStatus.READY && original.blocks().size() == 66, "nearby selection captures the complete six-chunk component");
        CityPondIdentity identity = new CityPondIdentity(1, 2, 3, 32, 16, 100, 9);
        CityPondIntentState selected = CityPondIntentState.empty(identity).begin(world.current, original);
        CityPondIntentStore.save(file, selected);
        CampaignCityPondFill beforeRestart = new CampaignCityPondFill(world.current, original);
        CityPondFillResult prefix = CityPondSafety.fill(world, beforeRestart.pond, 0, 17);
        check(prefix.writes() == 17 && world.waters == 0, "complete intent is durable before first bounded fill slice");
        CityPondIntentState restored = CityPondIntentStore.load(file, identity);
        check(restored.pending() != null && restored.pending().chunks().size() == 6, "restart retains all original positions and six chunks");
        world.loaded.clear(); access.boot(world);
        world.dependencies = new CityPondDependencies<>(access);
        CampaignCityPondFill resumed = new CampaignCityPondFill(restored.pending().ownerChunk(),
                new CityPond(CityPondStatus.READY, restored.pending().blocks()));
        int slices = 0, resumedWrites = 0;
        while (resumed.next < resumed.pond.blocks().size() && slices++ < 200) {
            world.root(); world.dependencies.begin(world, world.current, access.tick, true);
            CityPondFillResult result = CityPondSafety.fill(world, resumed.pond, resumed.next, 3);
            resumed.next = result.next(); resumedWrites += result.writes();
            check(result.writes() <= 3 && (result.status() == CityPondStatus.READY || result.status() == CityPondStatus.UNLOADED),
                    "remote fill preserves bounded budget and resumable unloaded status");
            check(world.dependencies.requestedCount() <= 1 && world.dependencies.refusal() == null,
                    "durable fill only holds next dependency and is not discarded by inspection limit");
            if (!result.done()) check(CityPondIntentStore.load(file, identity).pending() != null, "unfinished fill never clears durable intent");
            access.advance();
        }
        check(resumed.next == 66 && resumedWrites == 49 && world.writes == 66 && world.waters == 0,
                "six-chunk restart fills remaining 49 cells without replay, water or whole-component residency");
        for (BlockState state : world.blocks.values()) check(state.is(Blocks.DIRT), "every original lava cell is safe land");
        CityPondIntentStore.save(file, restored.finish());
        check(CityPondIntentStore.load(file, identity).pending() == null, "only complete fill clears intent");
        world.dependencies.release(); access.advance();
        check(access.queue.activeCount() == 1, "sequential fill releases all extra leases at completion");
        System.out.println("PASS persisted six-chunk fill, 17 pre-restart + 49 resumed writes, at most one extra lease");
    }

    private static void ownership() {
        PondRemoteAccess access = new PondRemoteAccess(); PondRemoteWorld a = new PondRemoteWorld(access, key(0, 0)); access.boot(a);
        CityPondDependencies<PondRemoteWorld> dependencies = new CityPondDependencies<>(access);
        dependencies.begin(a, a.current, access.tick, false); dependencies.missing(pos(16, 64, 0));
        check(access.queue.pendingCount() == 1, "actual missing neighbor enters bounded queue");
        PondRemoteWorld b = new PondRemoteWorld(access, key(10, 10));
        dependencies.begin(b, b.current, access.tick, false);
        check(access.queue.pendingCount() == 0 && dependencies.requestedCount() == 0, "world change cancels unneeded old pending dependency");
        check(access.queue.holdsReady(a, 0, 0, a.rootOwner, access.tick), "world-change cleanup keeps unrelated builder lease");
        dependencies.missing(pos(176, 64, 160)); dependencies.release();
        check(access.queue.pendingCount() == 0, "explicit stop immediately releases its pending request");
        check(CityPondDependencies.chunk(pos(-1, 0, -17)) == key(-1, -2), "negative block coordinates preserve chunk identity");
        System.out.println("PASS cancel/world-change ownership isolation and negative-coordinate keys");
    }
}

final class PondRemoteWorld implements CityPondWorld {
    final PondRemoteAccess access;
    final long current;
    final UUID rootOwner = UUID.randomUUID();
    final Set<Long> loaded = new HashSet<>();
    final Map<CityPondPos, BlockState> blocks = new HashMap<>();
    CityPondDependencies<PondRemoteWorld> dependencies;
    boolean denyNeighbors;
    int writes, waters;
    PondRemoteWorld(PondRemoteAccess access, long current) { this.access = access; this.current = current; }
    void root() { access.prepare(this, current, rootOwner); }
    void lava(int x, int y, int z) { blocks.put(new CityPondPos(x, y, z), Blocks.LAVA.defaultBlockState()); }
    @Override public boolean loaded(CityPondPos p) {
        if (loaded.contains(CityPondDependencies.chunk(p))) return true;
        if (dependencies != null) dependencies.missing(p);
        return false;
    }
    @Override public boolean inside(CityPondPos p) { return p.y() >= -64 && p.y() < 320; }
    @Override public boolean editable(CityPondPos p) { return true; }
    @Override public int fluid(CityPondPos p) { return CampaignCityPonds.kind(blocks.getOrDefault(p, Blocks.AIR.defaultBlockState()).getFluidState()); }
    @Override public boolean seal(CityPondPos p) { blocks.put(p, Blocks.DIRT.defaultBlockState()); writes++; return true; }
    @Override public boolean water(CityPondPos p) { blocks.put(p, Blocks.WATER.defaultBlockState()); writes++; waters++; return true; }
}

record PondRemoteTicket(PondRemoteWorld world, long key, CompletableFuture<Boolean> future) {}

final class PondRemoteAccess implements CityPondDependencyAccess<PondRemoteWorld>, DhGroundObjectPrepareBackend<PondRemoteWorld> {
    final DhGroundObjectPrepareQueue<PondRemoteWorld> queue = new DhGroundObjectPrepareQueue<>(this);
    final Map<Long, PondRemoteTicket> tickets = new LinkedHashMap<>();
    long tick;
    void boot(PondRemoteWorld world) {
        world.root(); advance(); world.root(); advance(); world.root();
        CityPondRemoteChecks.check(world.loaded.contains(world.current), "builder current chunk prepared asynchronously");
    }
    void advance() {
        tick++;
        for (PondRemoteTicket ticket : List.copyOf(tickets.values())) if (!ticket.future().isDone()) {
            ticket.world().loaded.add(ticket.key()); ticket.future().complete(true);
        }
        queue.tick(tick, 1, 50);
        CityPondRemoteChecks.check(queue.inFlightCount() <= 1 && queue.activeCount() <= 5, "real preparation queue respects concurrency-one plus four ready slots");
    }
    @Override public boolean prepare(PondRemoteWorld world, long chunk, UUID owner) {
        return queue.offer(world, (int)chunk, (int)(chunk >> 32), 1, tick, owner)
                && queue.holdsReady(world, (int)chunk, (int)(chunk >> 32), owner, tick) && world.loaded.contains(chunk);
    }
    @Override public void release(PondRemoteWorld world, long chunk, UUID owner) { queue.releaseOwner(world, (int)chunk, (int)(chunk >> 32), owner); }
    @Override public boolean wanted(PondRemoteWorld world, int x, int z) { return !world.denyNeighbors || CityPondRemoteChecks.key(x, z) == world.current; }
    @Override public boolean captured(PondRemoteWorld world, int x, int z) { return true; }
    @Override public double millisPerTick(PondRemoteWorld world) { return 10; }
    @Override public CompletableFuture<Boolean> acquire(PondRemoteWorld world, int x, int z, long ticket, boolean actualWorld) {
        CityPondRemoteChecks.check(actualWorld, "pond dependencies require real FULL backend, never DH-only completion");
        CompletableFuture<Boolean> future = new CompletableFuture<>(); tickets.put(ticket, new PondRemoteTicket(world, CityPondRemoteChecks.key(x, z), future)); return future;
    }
    @Override public void ready(PondRemoteWorld world, int x, int z, long tick) {}
    @Override public void release(PondRemoteWorld world, int x, int z, long ticket) {
        tickets.remove(ticket); world.loaded.remove(CityPondRemoteChecks.key(x, z));
    }
    @Override public void failure(PondRemoteWorld world, int x, int z, Throwable failure) { throw new AssertionError(failure); }
}
