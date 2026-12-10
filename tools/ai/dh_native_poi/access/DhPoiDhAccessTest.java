package com.yourname.radaraddon.dh;

import com.yourname.radaraddon.RadarAddonMod;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;

public final class DhPoiDhAccessTest {
    private static int checks;

    public static void main(String[] args) throws Exception {
        check(DhPoiDhAccess.optional().isEmpty(), "No-DH optional lookup must be safe and empty");
        startupAndSubmission();
        cancellation();
        closeDuringForeignCall();
        boundedQueueAndExpiry();
        stuckCallIsNeverReplaced();
        failuresAreObservable();
        for (String jar : args) realApiContract(Path.of(jar));
        System.out.println("PASS " + checks + " assertions: actual adapter behavior and official public-API contracts");
    }

    private static DhPoiDhAccess access(DhPoiDhBridge bridge, AtomicLong clock, int capacity,
            long operationTimeout, long queueTimeout) {
        return new DhPoiDhAccess(bridge, clock::get, capacity, operationTimeout, queueTimeout, 1_000);
    }

    private static void startupAndSubmission() throws Exception {
        AtomicLong clock = new AtomicLong();
        DhPoiTestBridge bridge = new DhPoiTestBridge();
        ServerLevel world = new ServerLevel("world");
        try (DhPoiDhAccess access = access(bridge, clock, 4, 1_000_000, 2_000_000)) {
            check(!access.ready(world), "First ready answer should schedule discovery without blocking");
            await(() -> access.ready(world), "first discovery must eventually make ready true");
            DhPoiPublishHandle handle = access.publish(world, new LevelChunk(world, 2, -3));
            await(handle::terminal, "publication receipt");
            check(access.poll(handle) == DhPoiPublishState.SUBMITTED_UNCONFIRMED,
                    "DH acceptance must never mean stored/delivered/rendered completion");
            check(handle.detail().contains("unconfirmed"), "receipt must state its visibility limit");
            check(bridge.thread.get() != Thread.currentThread(), "foreign API must not execute on the caller thread");
            check(bridge.publishes.get() == 1, "one successful submission");
            DhPoiPublishHandle wrongWorld = access.publish(new ServerLevel("world"), new LevelChunk(world, 0, 0));
            check(wrongWorld.state() == DhPoiPublishState.REJECTED, "same-name world must not accept another world's chunk");
            check(bridge.publishes.get() == 1, "wrong-world submission must not touch DH");
        }
    }

    private static void cancellation() throws Exception {
        AtomicLong clock = new AtomicLong();
        DhPoiTestBridge bridge = new DhPoiTestBridge();
        bridge.blockSelection = true;
        ServerLevel world = new ServerLevel("world");
        try (DhPoiDhAccess access = access(bridge, clock, 4, 1_000_000, 2_000_000)) {
            access.ready(world);
            entered(bridge.entered, "blocked discovery");
            DhPoiPublishHandle pending = access.publish(world, new LevelChunk(world, 0, 0));
            access.cancelLevel(world);
            check(pending.state() == DhPoiPublishState.CANCELLED, "world unload cancels queued receipt");
            bridge.release.countDown();
            entered(bridge.exited, "cancelled discovery return");
            Thread.sleep(10);
            check(bridge.publishes.get() == 0, "cancelled world's chunks must never reach the publication API");
            check(pending.state() == DhPoiPublishState.CANCELLED, "late callback cannot resurrect cancelled work");
        } finally { bridge.release.countDown(); }
    }

    private static void boundedQueueAndExpiry() throws Exception {
        AtomicLong clock = new AtomicLong();
        DhPoiTestBridge bridge = new DhPoiTestBridge();
        bridge.blockSelection = true;
        ServerLevel world = new ServerLevel("world");
        try (DhPoiDhAccess access = access(bridge, clock, 2, 1_000, 50)) {
            access.ready(world);
            entered(bridge.entered, "queue blocker");
            DhPoiPublishHandle first = access.publish(world, new LevelChunk(world, 1, 0));
            DhPoiPublishHandle second = access.publish(world, new LevelChunk(world, 2, 0));
            DhPoiPublishHandle excess = access.publish(world, new LevelChunk(world, 3, 0));
            check(excess.state() == DhPoiPublishState.REJECTED, "bounded queue must reject excess work");
            clock.set(60);
            check(access.poll(first) == DhPoiPublishState.TIMED_OUT, "queued request deadline");
            check(access.poll(second) == DhPoiPublishState.TIMED_OUT, "queued expiry must remove all expired requests");
            bridge.release.countDown();
            entered(bridge.exited, "queue blocker exit");
            Thread.sleep(10);
            check(bridge.publishes.get() == 0, "expired queued work cannot be delivered later");
        } finally { bridge.release.countDown(); }
    }

    private static void closeDuringForeignCall() throws Exception {
        AtomicLong clock = new AtomicLong();
        DhPoiTestBridge bridge = new DhPoiTestBridge();
        bridge.blockPublication = true;
        ServerLevel firstWorld = new ServerLevel("first");
        ServerLevel otherWorld = new ServerLevel("other");
        DhPoiDhAccess access = access(bridge, clock, 2, 1_000, 2_000);
        try {
            DhPoiPublishHandle active = access.publish(firstWorld, new LevelChunk(firstWorld, 1, 0));
            entered(bridge.entered, "close blocker");
            DhPoiPublishHandle queued = access.publish(otherWorld, new LevelChunk(otherWorld, 2, 0));
            access.close();
            check(active.state() == DhPoiPublishState.CANCELLED, "close cancels the active receipt without waiting");
            check(queued.state() == DhPoiPublishState.CANCELLED, "close cancels other-world queued work");
            check(!access.ready(otherWorld), "closed adapter must not start new discovery");
            check(access.publish(otherWorld, new LevelChunk(otherWorld, 3, 0)).state() == DhPoiPublishState.UNAVAILABLE,
                    "close must not spawn another worker for new publication");
            bridge.release.countDown();
            entered(bridge.exited, "closed foreign call exit");
            Thread.sleep(10);
            check(active.state() == DhPoiPublishState.CANCELLED, "late success cannot overwrite close cancellation");
            check(bridge.publishes.get() == 1, "close retains at most the already-running foreign call");
        } finally { bridge.release.countDown(); access.close(); }
    }

    private static void stuckCallIsNeverReplaced() throws Exception {
        AtomicLong clock = new AtomicLong();
        DhPoiTestBridge bridge = new DhPoiTestBridge();
        bridge.blockPublication = true;
        ServerLevel world = new ServerLevel("world");
        try (DhPoiDhAccess access = access(bridge, clock, 2, 20, 100)) {
            DhPoiPublishHandle active = access.publish(world, new LevelChunk(world, 1, 0));
            entered(bridge.entered, "stuck publication");
            DhPoiPublishHandle queued = access.publish(world, new LevelChunk(world, 2, 0));
            clock.set(30);
            check(access.poll(active) == DhPoiPublishState.TIMED_OUT, "active foreign call must time out");
            check(queued.state() == DhPoiPublishState.CANCELLED, "quarantine cancels queued references");
            for (int i = 0; i < 50; i++) {
                check(!access.ready(world), "quarantined adapter remains unavailable");
                check(access.publish(world, new LevelChunk(world, i + 3, 0)).state() == DhPoiPublishState.UNAVAILABLE,
                        "quarantined worker must reject new work");
            }
            check(bridge.publishes.get() == 1, "retries must not create replacement calls/threads");
            bridge.release.countDown();
            entered(bridge.exited, "late foreign return");
            Thread.sleep(10);
            check(active.state() == DhPoiPublishState.TIMED_OUT, "late success cannot overwrite timeout");
            check(!access.ready(world), "late return does not automatically reopen circuit");
        } finally { bridge.release.countDown(); }
    }

    private static void failuresAreObservable() throws Exception {
        AtomicLong clock = new AtomicLong();
        DhPoiTestBridge bridge = new DhPoiTestBridge();
        bridge.fail = true;
        int previousWarnings = RadarAddonMod.LOGGER.warnings.get();
        ServerLevel world = new ServerLevel("world");
        try (DhPoiDhAccess access = access(bridge, clock, 2, 1_000, 2_000)) {
            DhPoiPublishHandle failed = access.publish(world, new LevelChunk(world, 0, 0));
            await(failed::terminal, "foreign failure receipt");
            check(failed.state() == DhPoiPublishState.FAILED, "foreign exception must produce failure, never acceptance");
            check(failed.detail().contains("IllegalStateException"), "failure reason remains diagnosable");
            await(() -> RadarAddonMod.LOGGER.warnings.get() > previousWarnings, "failure log");
            check(RadarAddonMod.LOGGER.warnings.get() > previousWarnings, "foreign exception must be logged");
        }
    }

    /** Uses the actual API classes from the official jar, with deliberately controlled implementations. */
    private static void realApiContract(Path jar) throws Exception {
        try (URLClassLoader loader = new URLClassLoader(new java.net.URL[] {jar.toUri().toURL()},
                DhPoiDhAccessTest.class.getClassLoader())) {
            String prefix = "com.seibel.distanthorizons.api.";
            Class<?> api = Class.forName(prefix + "DhApi", true, loader);
            Class<?> delayed = Class.forName(prefix + "DhApi$Delayed", true, loader);
            Class<?> worldType = Class.forName(prefix + "interfaces.world.IDhApiWorldProxy", true, loader);
            Class<?> levelType = Class.forName(prefix + "interfaces.world.IDhApiLevelWrapper", true, loader);
            Class<?> repoType = Class.forName(prefix + "interfaces.data.IDhApiTerrainDataRepo", true, loader);
            Class<?> resultType = Class.forName(prefix + "objects.DhApiResult", true, loader);
            Object accepted = resultType.getMethod("createSuccess").invoke(null);
            Object rejected = resultType.getMethod("createFail", String.class).invoke(null, "test denial");
            ServerLevel wanted = new ServerLevel("same-name");
            ServerLevel other = new ServerLevel("same-name");
            Object exact = Proxy.newProxyInstance(loader, new Class<?>[] {levelType},
                    (proxy, method, values) -> method.getName().equals("getWrappedMcObject") ? wanted : null);
            Object wrong = Proxy.newProxyInstance(loader, new Class<?>[] {levelType},
                    (proxy, method, values) -> method.getName().equals("getWrappedMcObject") ? other : null);
            List<Object> wrappers = new ArrayList<>(List.of(wrong, exact));
            boolean[] readOnly = {false};
            Object world = Proxy.newProxyInstance(loader, new Class<?>[] {worldType}, (proxy, method, values) -> switch (method.getName()) {
                case "worldLoaded" -> true;
                case "getReadOnly" -> readOnly[0];
                case "getAllLoadedLevelWrappers" -> wrappers;
                default -> null;
            });
            LevelChunk chunk = new LevelChunk(wanted, -9, 7);
            AtomicInteger calls = new AtomicInteger();
            Object[] reply = {accepted};
            Object repository = Proxy.newProxyInstance(loader, new Class<?>[] {repoType}, (proxy, method, values) -> {
                if (method.getName().equals("overwriteChunkDataAsync")) {
                    check(values[0] == exact, "real API receives exact world wrapper");
                    Object[] nativeObjects = (Object[]) values[1];
                    check(nativeObjects.length == 2 && nativeObjects[0] == chunk && nativeObjects[1] == wanted,
                            "real API native argument order is ChunkAccess, Level");
                    calls.incrementAndGet();
                    return reply[0];
                }
                return null;
            });
            Field worldField = delayed.getField("worldProxy");
            delayed.getField("terrainRepo").set(null, repository);
            worldField.set(null, world);
            DhPoiReflectiveDhBridge bridge = new DhPoiReflectiveDhBridge(loader);
            DhPoiDhContext selected = bridge.select(wanted);
            check(selected != null && selected.wrapper() == exact, "real jar selects world by object identity");
            check(bridge.publish(selected, wanted, chunk).accepted(), "official API success result is understood");
            reply[0] = rejected;
            DhPoiDhReply denied = bridge.publish(selected, wanted, chunk);
            check(!denied.accepted() && denied.detail().contains("test denial"), "official rejection result remains visible");
            readOnly[0] = true;
            check(bridge.select(wanted) == null, "read-only DH world is not writable");
            readOnly[0] = false;
            wrappers.clear();
            for (int i = 0; i < 64; i++) wrappers.add(wrong);
            wrappers.add(exact);
            check(bridge.select(wanted) == null, "wrapper enumeration is bounded");
            worldField.set(null, null);
            check(!bridge.publish(selected, wanted, chunk).accepted(), "stale DH world must not receive data");
            check(calls.get() == 2, "ownership changes must prevent foreign write invocation");
            System.out.println("PASS official jar API " + api.getMethod("getApiMajorVersion").invoke(null) + "."
                    + api.getMethod("getApiMinorVersion").invoke(null) + "."
                    + api.getMethod("getApiPatchVersion").invoke(null) + ": " + jar.getFileName());
        }
    }

    private static void await(BooleanSupplier condition, String label) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() - deadline >= 0) throw new AssertionError("Timed out: " + label);
            Thread.sleep(1);
        }
    }

    private static void entered(CountDownLatch latch, String label) throws Exception {
        if (!latch.await(2, TimeUnit.SECONDS)) throw new AssertionError("Timed out: " + label);
    }

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
    }
}

final class DhPoiTestBridge implements DhPoiDhBridge {
    final CountDownLatch entered = new CountDownLatch(1);
    final CountDownLatch release = new CountDownLatch(1);
    final CountDownLatch exited = new CountDownLatch(1);
    final AtomicInteger publishes = new AtomicInteger();
    final java.util.concurrent.atomic.AtomicReference<Thread> thread = new java.util.concurrent.atomic.AtomicReference<>();
    boolean blockSelection;
    boolean blockPublication;
    boolean fail;

    @Override
    public DhPoiDhContext select(ServerLevel world) {
        thread.compareAndSet(null, Thread.currentThread());
        if (fail) throw new IllegalStateException("controlled foreign failure");
        if (blockSelection) block();
        return new DhPoiDhContext(this, this, world);
    }

    @Override
    public DhPoiDhReply publish(DhPoiDhContext context, ServerLevel world, LevelChunk chunk) {
        publishes.incrementAndGet();
        if (blockPublication) block();
        return new DhPoiDhReply(true, "accepted but unconfirmed");
    }

    private void block() {
        entered.countDown();
        for (;;) {
            try { release.await(); break; }
            catch (InterruptedException ignored) { /* model an uncooperative foreign API */ }
        }
        exited.countDown();
    }
}
