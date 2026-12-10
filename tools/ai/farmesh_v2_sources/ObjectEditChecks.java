package com.yourname.radaraddon.dhground;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Production store/lease state machines with explicitly controlled detached job completions, not a live light engine. */
final class ObjectEditChecks {
    private static int assertions;
    private static final int X = -3, Z = 7;
    private static void check(boolean value, String reason) { assertions++; if (!value) throw new AssertionError(reason); }

    static int run() throws Exception {
        edits(); lease(); exceptionalCleanup();
        System.out.println("EDIT_STATE_PASS assertions=" + assertions
                + " cases=repeat-before-first/repeat-during-confirmation/stale-result/late-release/finite-timeout/stack-throttle/fatal-cleanup fixture=controlled-job-completion");
        return assertions;
    }

    private static DhGroundObjectChunk chunk(int blockLight) {
        int[] offsets = new int[257]; Arrays.fill(offsets, 1); offsets[0] = 0;
        byte[] lights = new byte[6]; Arrays.fill(lights, (byte) (0xf0 | blockLight));
        return new DhGroundObjectChunk(X, Z, -64, 320, 0, offsets, new short[]{0}, new short[]{1},
                new int[]{0x808080}, new byte[]{1}, new String[]{"minecraft:stone"}, new byte[]{0}, new short[]{0}, lights);
    }

    @SuppressWarnings("unchecked")
    private static <T> T field(Object object, String name) throws Exception {
        Field field = object.getClass().getDeclaredField(name); field.setAccessible(true); return (T) field.get(object);
    }
    private static void invoke(DhGroundObjectStore store, String name, long tick) throws Exception {
        Method method = DhGroundObjectStore.class.getDeclaredMethod(name, long.class, long.class); method.setAccessible(true);
        try { method.invoke(store, tick, System.nanoTime() + 1_000_000_000L); }
        catch (InvocationTargetException failure) {
            if (failure.getCause() instanceof Error fatal) throw fatal;
            if (failure.getCause() instanceof Exception cause) throw cause;
            throw failure;
        }
    }
    private static DhGroundObjectEntry entry(DhGroundObjectStore store) throws Exception {
        return ObjectEditChecks.<LinkedHashMap<Long, DhGroundObjectEntry>>field(store, "entries").get(DhGroundObjectChunk.key(X, Z));
    }
    private static DhGroundObjectEdit edit(DhGroundObjectStore store) throws Exception {
        return ObjectEditChecks.<LinkedHashMap<Long, DhGroundObjectEdit>>field(store, "edits").get(DhGroundObjectChunk.key(X, Z));
    }
    private static DhGroundObjectJob job(DhGroundObjectStore store, CompletableFuture<DhGroundObjectChunk> future) throws Exception {
        DhGroundObjectEntry entry = entry(store);
        DhGroundObjectJob job = new DhGroundObjectJob(entry, null); job.palette = List.of(); job.buildFuture = future;
        Field field = DhGroundObjectStore.class.getDeclaredField("job"); field.setAccessible(true); field.set(store, job);
        ObjectEditChecks.<LinkedHashMap<Long, DhGroundObjectEntry>>field(store, "pending").remove(entry.key);
        return job;
    }
    private static void complete(DhGroundObjectStore store, int blockLight, long tick) throws Exception {
        job(store, CompletableFuture.completedFuture(chunk(blockLight))); invoke(store, "advance", tick);
    }
    private static void initial(DhGroundObjectStore store) throws Exception {
        store.request(X, Z, 0); DhGroundObjectEntry entry = entry(store); entry.diskKnown = true; entry.loading = false;
        check(store.importExisting(chunk(0), 0) && store.current(X, Z), "initial complete snapshot is current");
    }

    private static void edits() throws Exception {
        List<String> warnings = new ArrayList<>();
        try (DhGroundObjectStore store = new DhGroundObjectStore(Files.createTempDirectory(Path.of("."), "edit-state-"), 7, 8, warnings::add)) {
            initial(store); long initialRevision = store.get(X, Z).revision;
            store.changed(X, Z, 10);
            check(!store.current(X, Z) && edit(store).readyAt == 12 && edit(store).confirmAt == 30, "edit waits two ticks and reserves a second observation");
            CompletableFuture<DhGroundObjectChunk> old = new CompletableFuture<>(); job(store, old);
            store.changed(X, Z, 13); old.complete(chunk(3)); invoke(store, "advance", 14);
            check(field(store, "job") == null && store.get(X, Z).revision == initialRevision, "old first job cannot publish after another edit");
            check(!edit(store).confirming && edit(store).readyAt == 15 && !store.current(X, Z), "old completion cannot confirm the new edit");
            complete(store, 14, 17);
            check(edit(store).confirming && edit(store).readyAt == 33 && !store.current(X, Z), "first fresh result is provisional until confirmation");
            check(ObjectEditChecks.<LinkedHashMap<Long, Long>>field(store, "verified").isEmpty(), "provisional light result has no disk revision proof");
            CompletableFuture<DhGroundObjectChunk> oldConfirm = new CompletableFuture<>(); job(store, oldConfirm);
            store.changed(X, Z, 34); oldConfirm.complete(chunk(14)); invoke(store, "advance", 35);
            check(!edit(store).confirming && edit(store).confirmAt == 54 && !store.current(X, Z), "repeated edit invalidates an in-progress confirmation");
            complete(store, 0, 38);
            check(!store.current(X, Z) && edit(store).readyAt == 54, "new edit restarts its own confirmation deadline");
            invoke(store, "scheduleEdits", 53);
            check(ObjectEditChecks.<LinkedHashMap<Long, DhGroundObjectEntry>>field(store, "pending").isEmpty(), "confirmation cannot be scheduled before its deadline");
            invoke(store, "scheduleEdits", 54);
            check(ObjectEditChecks.<LinkedHashMap<Long, DhGroundObjectEntry>>field(store, "pending").containsKey(entry(store).key), "confirmation becomes eligible at its own deadline");
            complete(store, 0, 56);
            check(store.current(X, Z) && edit(store) == null && store.get(X, Z).revision > initialRevision, "second current-generation observation completes the edit");
            check(ObjectEditChecks.<LinkedHashMap<Long, Long>>field(store, "verified").get(entry(store).key) == store.get(X, Z).revision, "only final confirmation installs a revision proof");

            store.changed(X, Z, 70); long retained = store.get(X, Z).revision;
            for (long tick : new long[]{73, 74, 273}) {
                CompletableFuture<DhGroundObjectChunk> failed = new CompletableFuture<>();
                failed.completeExceptionally(new IllegalStateException("outer build failure", new IllegalArgumentException("root fixture failure")));
                job(store, failed); invoke(store, "advance", tick);
                check(!store.current(X, Z) && store.get(X, Z).revision == retained && field(store, "job") == null, "failed detached build retains complete data without ending edit confirmation");
                if (tick == 74) check(warnings.size() == 1, "repeated failure is throttled for 200 ticks");
            }
            check(warnings.size() == 2 && warnings.get(0).contains("Caused by: java.lang.IllegalArgumentException: root fixture failure")
                    && warnings.get(0).contains("ObjectEditChecks.edits"), "throttled warning preserves real stack and asynchronous root cause");
            AssertionError fatal = new AssertionError("fatal build fixture"); CompletableFuture<DhGroundObjectChunk> failed = new CompletableFuture<>();
            failed.completeExceptionally(fatal); job(store, failed);
            try { invoke(store, "advance", 274); throw new AssertionError("fatal error swallowed"); }
            catch (AssertionError expected) { check(expected == fatal && field(store, "job") == null, "fatal build error cleans the private job then propagates"); }
        }
    }

    private static void lease() throws Exception {
        try (DhGroundObjectStore store = new DhGroundObjectStore(Files.createTempDirectory(Path.of("."), "edit-lease-"), 7, 8, null)) {
            initial(store); LeaseBackend backend = new LeaseBackend(); DhGroundObjectPrepareQueue<DhGroundObjectStore> queue = new DhGroundObjectPrepareQueue<>(backend);
            UUID owner = new UUID(17, 19); queue.offer(store, X, Z, 0, 1, owner); queue.tick(1, 1, 35); queue.tick(2, 1, 35);
            for (int tick = 20; tick <= 1300; tick += 20) { queue.offer(store, X, Z, 0, tick, owner); queue.tick(tick, 1, 35); }
            check(queue.holdsReady(store, X, Z, owner, 1300) && backend.releases == 0, "legally renewed FULL lease survives beyond the generation timeout");
            store.changed(X, Z, 1300); queue.releaseOwner(store, X, Z, owner); queue.tick(1301, 1, 35);
            check(queue.activeCount() == 1 && backend.releases == 0 && !store.current(X, Z), "long-held lease is not released before final edit confirmation");
            complete(store, 14, 1303); queue.tick(1319, 1, 35);
            check(queue.activeCount() == 1 && backend.releases == 0 && !store.current(X, Z), "provisional light observation keeps the released owner's ready ticket");
            complete(store, 14, 1322); queue.tick(1323, 1, 35);
            check(queue.activeCount() == 0 && backend.releases == 1 && queue.completed == 1, "confirmed light observation releases the private ready ticket once");
            store.changed(X, Z, 1400); queue.offer(store, X, Z, 0, 1400, owner); queue.tick(1400, 1, 35); queue.tick(1401, 1, 35);
            queue.releaseOwner(store, X, Z, owner); queue.tick(1402, 1, 35); queue.tick(1603, 1, 35);
            check(queue.activeCount() == 0 && backend.releases == 2 && queue.timedOut == 1, "missing confirmation still has finite grace after owner release");
        }
    }

    private static void exceptionalCleanup() throws Exception {
        LeaseBackend backend = new LeaseBackend(); DhGroundObjectPrepareQueue<DhGroundObjectStore> queue = new DhGroundObjectPrepareQueue<>(backend);
        try (DhGroundObjectStore store = new DhGroundObjectStore(Files.createTempDirectory(Path.of("."), "edit-error-"), 7, 8, null)) {
            backend.acquireFailure = new NoClassDefFoundError("unsupported fixture");
            queue.offer(store, X, Z, 0, 1, new UUID(1, 1)); queue.tick(1, 1, 35);
            check(backend.releases == 1 && queue.activeCount() == 0 && queue.failed == 1, "synchronous linkage failure releases acquired private resources");
            AssertionError fatal = new AssertionError("fatal acquire fixture"); backend.acquireFailure = fatal;
            queue.offer(store, X, Z, 0, 300, new UUID(1, 1));
            try { queue.tick(300, 1, 35); throw new AssertionError("fatal acquire swallowed"); }
            catch (AssertionError expected) { check(expected == fatal && backend.releases == 2 && queue.activeCount() == 0, "fatal acquire cleans private resources then propagates"); }
        }
        DhGroundObjectGenerationGate gate = new DhGroundObjectGenerationGate(); AssertionError fatal = new AssertionError("fatal scanner fixture");
        try { DhGroundObjectSavedChunkProbe.exists((pos, visitor) -> { throw fatal; }, new net.minecraft.world.level.ChunkPos(0, 0), gate.acquire(1));
            throw new AssertionError("fatal scanner swallowed"); }
        catch (AssertionError expected) { check(expected == fatal && gate.count() == 0, "synchronous scanner fatal releases physical permit before propagating"); }
    }

    private static final class LeaseBackend implements DhGroundObjectPrepareBackend<DhGroundObjectStore> {
        int releases; Error acquireFailure;
        public boolean wanted(DhGroundObjectStore world, int x, int z) { return true; }
        public boolean captured(DhGroundObjectStore world, int x, int z) { return world.current(x, z); }
        public double millisPerTick(DhGroundObjectStore world) { return 0; }
        public CompletableFuture<Boolean> acquire(DhGroundObjectStore world, int x, int z, long ticket, boolean actual) {
            if (acquireFailure != null) throw acquireFailure;
            return CompletableFuture.completedFuture(true);
        }
        public void ready(DhGroundObjectStore world, int x, int z, long tick) { world.prepared(x, z, tick); }
        public void release(DhGroundObjectStore world, int x, int z, long ticket) { releases++; }
        public void failure(DhGroundObjectStore world, int x, int z, Throwable failure) { }
    }
}
