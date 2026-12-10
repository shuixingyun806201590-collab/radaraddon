package com.yourname.radaraddon.dh;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.dhground.DhGroundObjectPrepareQueue;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;

/** Runs production service, queue, backend, revision tracking and optional adapter. */
public final class DhPoiServerTest {
    private static int checks;
    private static final TickEvent.ServerTickEvent END = new TickEvent.ServerTickEvent(TickEvent.Phase.END);

    public static void main(String[] args) throws Exception {
        if (args.length > 0) {
            if (args[0].equals("grace")) acceptedThenEditedMustKeepGrace();
            if (args[0].equals("border")) exactWorldBorder();
            System.out.println("PASS regression " + args[0]);
            return;
        }
        configDefaultsAndFallback();
        revisionsAndRetryLimits();
        acceptedThenEditedMustKeepGrace();
        exactWorldBorder();
        viewerValidation();
        identityExpiryAndCaps();
        generationGateEpochs();
        physicalCancellationAndThreadOwnership();
        readyLeaseAndPressureCleanup();
        boundedQueueAndNoImplicitGeneration();
        lateDhAfterUnsubscribeAndStop();
        preparationFailureAndStopEpoch();
        requestTimeoutRetainsPhysicalPermit();
        System.out.println("PASS " + checks + " assertions: actual DH POI service, prepare queue/backend, revision and lifecycle behavior");
    }

    private static void configDefaultsAndFallback() throws Exception {
        check(DhConfig.poi() && DhConfig.poiRadius() == 8192 && DhConfig.poiConcurrency() == 2
                && DhConfig.poiMaxMspt() == 35, "default native POI budgets");
        ForgeConfigSpec.IntValue radius = (ForgeConfigSpec.IntValue) field(DhConfig.class, "POI_RADIUS").get(null);
        ForgeConfigSpec.BooleanValue enabled = (ForgeConfigSpec.BooleanValue) field(DhConfig.class, "POI").get(null);
        radius.unavailable = true; enabled.unavailable = true;
        check(DhConfig.poiRadius() == 8192 && DhConfig.poi(), "config lifecycle fallback is explicit");
        radius.unavailable = false; enabled.unavailable = false;
    }

    private static void acceptedThenEditedMustKeepGrace() throws Exception {
        try (DhPoiDhAccess access = adapter(new DhPoiServerTestBridge())) {
            DhPoiUpdates updates = new DhPoiUpdates();
            updates.changed(0, 0, 0);
            DhPoiUpdate first = updates.next(10);
            updates.submitted(first, receipt(DhPoiPublishState.SUBMITTED_UNCONFIRMED));
            updates.poll(access, 11);
            updates.changed(0, 0, 12);
            check(updates.next(22) == null,
                    "new edit after native acceptance must retain preceding 40-tick grace, not shorten it to ten ticks");
            check(updates.next(51) == first, "latest revision becomes eligible when prior submission grace ends");
        }
    }

    private static void revisionsAndRetryLimits() throws Exception {
        try (DhPoiDhAccess access = adapter(new DhPoiServerTestBridge())) {
            DhPoiUpdates updates = new DhPoiUpdates();
            updates.changed(-3, 7, 0); updates.changed(-3, 7, 5);
            check(updates.size() == 1 && updates.next(14) == null, "same-chunk edits merge and wait for quiet");
            DhPoiUpdate edit = updates.next(15);
            check(edit != null && edit.revision == 2 && DhPoiUpdates.x(edit.key) == -3
                    && DhPoiUpdates.z(edit.key) == 7, "latest revision and signed coordinates survive merge");
            DhPoiPublishHandle inFlight = new DhPoiPublishHandle(1);
            updates.submitted(edit, inFlight); updates.changed(-3, 7, 16);
            check(updates.next(100) == null, "in-flight revision never gets a concurrent submission");
            inFlight.finish(DhPoiPublishState.SUBMITTED_UNCONFIRMED, "not storage/render acknowledgement");
            updates.poll(access, 17);
            check(edit.submittedRevision == 2 && edit.revision == 3 && !updates.releasable(-3, 7, 100),
                    "old in-flight success cannot retire a later edit");
            check(updates.next(56) == null && updates.next(57) == edit, "in-flight edits resend after finite grace");
            updates.submitted(edit, receipt(DhPoiPublishState.SUBMITTED_UNCONFIRMED));
            updates.poll(access, 58);
            check(!updates.releasable(-3, 7, 97) && updates.releasable(-3, 7, 98), "finite unconfirmed retention");
            updates.poll(access, 98);
            check(updates.size() == 0 && updates.submittedUnconfirmed == 2, "only unconfirmed submissions are counted");
            for (DhPoiPublishState state : DhPoiPublishState.values())
                check(!state.name().equals("CONFIRMED") && !state.name().equals("RENDERED"), "adapter exposes no invented visibility state");

            updates.changed(8, 9, 100);
            long attemptAt = 110;
            for (int attempt = 1; attempt <= DhPoiUpdates.MAX_ATTEMPTS; attempt++) {
                edit = updates.next(attemptAt);
                check(edit != null, "bounded retry is eligible");
                updates.submitted(edit, receipt(DhPoiPublishState.FAILED));
                updates.poll(access, attemptAt);
                if (attempt < DhPoiUpdates.MAX_ATTEMPTS) {
                    check(updates.next(attemptAt + 40L * attempt - 1) == null, "retry obeys increasing tick delay");
                    attemptAt += 40L * attempt;
                }
            }
            check(updates.failed == 3 && updates.size() == 0, "three failures abandon only that edit revision");
            updates.changed(8, 9, 500);
            check(updates.next(510) != null, "a new real edit can retry after an abandoned revision");
            updates.clear();
            updates.changed(1, 1, 0); edit = updates.next(10);
            updates.submitted(edit, receipt(DhPoiPublishState.FAILED)); updates.changed(1, 1, 11);
            updates.poll(access, 12);
            check(edit.attempts == 0 && updates.next(21) == edit, "failure of old in-flight revision does not consume new revision attempts");

            updates.clear();
            for (int x = 0; x < DhPoiUpdates.CAPACITY; x++) updates.changed(x, 0, 0);
            updates.changed(0, 0, 1); updates.changed(500, 0, 1);
            check(updates.size() == 256 && updates.dropped == 1, "dirty cap rejects new keys while existing keys can merge");
            DhPoiUpdate first = updates.next(11);
            updates.later(first, 11);
            check(updates.next(11) != first, "unloaded chunk probe cannot starve following chunks");
            updates.poll(access, 1202);
            check(updates.size() == 0, "stale unsendable revisions expire");
        }
    }

    private static void exactWorldBorder() throws Exception {
        try (DhPoiServerTestSession session = session()) {
            ServerLevel level = session.level;
            level.border.minX = level.border.minZ = -100;
            level.border.maxX = level.border.maxZ = 100;
            check(DhPoiServer.observes(level, 90, 0, 9), "entire footprint inside a partial border chunk is allowed");
            check(!DhPoiServer.observes(level, 99, 0, 2), "whole building footprint must not cross border inside an intersecting chunk");
            session.player.x = 101;
            tick();
            check(!DhPoiServer.available(level), "viewer outside exact border cannot authorize preparation through partial chunk overlap");
        }
    }

    private static void viewerValidation() throws Exception {
        stop(); defaults();
        ServerLevel fake = new ServerLevel("fake"); fake.live = false;
        DhPoiServer.demand(new ServerPlayer(fake), true, 4096);
        check(fake.serverReads == 0 && worlds().isEmpty(), "fake level is rejected before server/chunk access");
        try (DhPoiServerTestSession session = session()) {
            ServerLevel level = session.level;
            ServerPlayer player = session.player;
            check(DhPoiServer.available(level), "native world becomes available after asynchronous first discovery");
            check(DhPoiServer.observes(level, 500, 0, 10), "valid server-owned viewer grants covered footprint");
            check(!DhPoiServer.observes(level, Double.NaN, 0, 1)
                    && !DhPoiServer.observes(level, 0, 0, -1)
                    && !DhPoiServer.observes(level, 0, 0, Double.POSITIVE_INFINITY), "invalid footprint values rejected");
            DhPoiServer.demand(player, true, 16384);
            check(watches().get(player).radius == 8192, "server radius cap overrides client intent");
            DhPoiServer.demand(player, true, 512);
            check(!DhPoiServer.observes(level, 510, 0, 4), "whole footprint must fit viewer circle");
            check(!DhPoiServer.prepareChunk(level, 40, 0, UUID.randomUUID()), "out-of-viewer chunk cannot acquire lease");
            check(level.chunks.added == 0, "rejected demand performs no generation");
            player.x = 50_000_000;
            player.ship = new Vec3(10, 64, 10);
            tick();
            check(DhPoiServer.available(level), "server-resolved ship position is used instead of shipyard entity coordinates");
            player.ship = new Vec3(Double.NaN, 64, 10);
            tick();
            check(!DhPoiServer.available(level), "invalid resolved ship position revokes demand");
        }
        for (int reason = 0; reason < 5; reason++) {
            try (DhPoiServerTestSession session = session()) {
                if (reason == 0) session.player.removed = true;
                if (reason == 1) session.player.connection = null;
                if (reason == 2) session.player.x = Double.POSITIVE_INFINITY;
                if (reason == 3) session.level.shipyards.add(new ChunkPos(0, 0).toLong());
                if (reason == 4) session.player.currentLevel = new ServerLevel("other");
                tick();
                check(!DhPoiServer.available(session.level) && watches().isEmpty() && worlds().isEmpty(),
                        "invalid/removed/disconnected/crossworld viewer cleans world state: " + reason);
            }
        }
        stop(); defaults();
        ServerLevel invalid = new ServerLevel("invalid");
        ServerPlayer invalidPlayer = new ServerPlayer(invalid);
        DhPoiServer.demand(invalidPlayer, true, 511); DhPoiServer.demand(invalidPlayer, true, 16385);
        check(watches().isEmpty(), "out-of-protocol radius cannot register viewer");
        Thread foreign = new Thread(() -> DhPoiServer.demand(invalidPlayer, true, 4096));
        foreign.start(); foreign.join(1000);
        check(!foreign.isAlive() && watches().isEmpty(), "off-server demand cannot mutate preparation state");
        DhPoiServer.demand(invalidPlayer, true, 4096);
        check(!DhPoiServer.available(invalid) && !DhPoiServer.prepareChunk(invalid, 0, 0, UUID.randomUUID())
                && invalid.chunks.added == 0, "without a matching DH API, demand cannot initiate preparation");
        stop();
    }

    private static void identityExpiryAndCaps() throws Exception {
        try (DhPoiServerTestSession session = session()) {
            ServerLevel sameName = new ServerLevel(session.level.name);
            check(!DhPoiServer.available(sameName), "dimension name cannot substitute another world object");
            for (int i = 0; i < 120; i++) tick();
            check(DhPoiServer.available(session.level), "subscription includes its 120th tick");
            tick();
            check(!DhPoiServer.available(session.level) && worlds().isEmpty(), "expired subscription cleans up without client notification");
        }
        try (DhPoiServerTestSession session = session()) {
            for (int i = 0; i < 80; i++) DhPoiServer.demand(new ServerPlayer(session.level), true, 512);
            check(watches().size() == 64, "viewer cap is enforced");
        }
        try (DhPoiServerTestSession session = session()) {
            for (int i = 0; i < 12; i++) DhPoiServer.demand(new ServerPlayer(new ServerLevel("world" + i)), true, 512);
            check(worlds().size() == 8, "world cap is enforced");
        }
    }

    private static void generationGateEpochs() {
        DhPoiGenerationGate gate = new DhPoiGenerationGate();
        List<DhPoiGenerationPermit> permits = new ArrayList<>();
        for (int i = 0; i < 4; i++) permits.add(gate.acquire(99));
        check(gate.count() == 4 && gate.acquire(99) == null, "physical gate clamps maximum concurrency to four");
        permits.get(0).release(); permits.get(0).release();
        check(gate.count() == 3, "physical release is idempotent");
        gate.stopped(); DhPoiGenerationPermit fresh = gate.acquire(1);
        permits.get(1).release(); permits.get(2).release(); permits.get(3).release();
        check(gate.count() == 1, "late previous-server completion cannot reduce next server epoch permit");
        fresh.release();
        check(gate.count() == 0 && gate.acquire(0) == null, "gate zero disables new work");
    }

    private static void physicalCancellationAndThreadOwnership() throws Exception {
        try (DhPoiServerTestSession session = session()) {
            config("POI_CONCURRENCY", 1);
            ServerLevel level = session.level;
            UUID firstOwner = UUID.randomUUID(), nextOwner = UUID.randomUUID();
            check(!DhPoiServer.prepareChunk(level, 0, 0, firstOwner), "initial lease queues but does not synchronously load");
            tick(); await(() -> level.chunks.requests.get() == 1, "first physical FULL request");
            check(level.chunks.requestThread != Thread.currentThread()
                    && level.chunks.requestedStatus == ChunkStatus.FULL && level.chunks.requestedCreate,
                    "public FULL future is requested off the main thread without waiting");
            check(level.chunks.offThreadTicketCalls == 0 && level.chunks.lastRadius == 0,
                    "FULL non-ticking ticket is owned by server thread");
            check(producer().physicalCount() == 1, "physical request counted");
            DhPoiServer.releasePrepared(level, 0, 0, firstOwner);
            check(level.chunks.tickets.isEmpty() && prepare().activeCount() == 0, "owner cancellation immediately releases own ticket/private queue");
            check(!level.chunks.future(0, 0).isCancelled() && producer().physicalCount() == 1,
                    "subscriber cancellation does not cancel shared vanilla future or refund physical permit");
            DhPoiServer.prepareChunk(level, 1, 0, nextOwner); tick();
            check(level.chunks.requests.get() == 1 && prepare().pendingCount() == 1, "cancelled physical work prevents replacement oversubscription");
            level.chunks.complete(0, 0);
            await(() -> producerUnchecked().physicalCount() == 0, "cancelled work physically completes");
            tick(); await(() -> level.chunks.requests.get() == 2, "next physical request after completion");
            DhPoiServer.demand(session.player, false, 4096); tick();
            check(level.chunks.tickets.isEmpty() && worlds().isEmpty() && producer().physicalCount() == 1,
                    "mode-off cleans demand and tickets while unfinished physical work remains counted");
            level.chunks.complete(1, 0); tick();
            check(level.chunks.requests.get() == 2 && prepare().activeCount() == 0 && producer().physicalCount() == 0,
                    "late vanilla completion after unsubscribe does not create new tickets/tasks");
        }
    }

    private static void readyLeaseAndPressureCleanup() throws Exception {
        try (DhPoiServerTestSession session = session()) {
            ServerLevel level = session.level; UUID owner = UUID.randomUUID();
            level.chunks.complete(2, 0);
            check(!DhPoiServer.prepareChunk(level, 2, 0, owner), "already loaded chunk still requires native FULL lease");
            tick(); await(() -> level.chunks.requests.get() == 1, "loaded chunk lease issued");
            await(() -> completedRequest(level, 2, 0), "completed private preparation receipt");
            tick();
            check(DhPoiServer.prepareChunk(level, 2, 0, owner), "completed lease and real loaded chunk allow construction");
            check(worlds().get(level).updates.size() == 1, "first FULL readiness requests native update only once");
            for (int i = 0; i < 3; i++) { DhPoiServer.prepareChunk(level, 2, 0, owner); tick(); }
            DhPoiUpdate edit = worlds().get(level).updates.next(DhPoiServer.tick() + 10);
            check(edit != null && edit.revision == 1, "renewing FULL lease does not dirty the unchanged chunk each tick");
            DhPoiServer.changed(level, 2, 0); DhPoiServer.changed(level, 2, 0);
            check(edit.revision == 3, "construction/final-shape edits coalesce in production service");
            DhPoiServer.releasePrepared(level, 2, 0, owner);
            level.server.mspt = 50;
            check(!DhPoiServer.hasBudget(level), "MSPT pressure stops new building/generation work");
            int requests = level.chunks.requests.get();
            DhPoiServer.prepareChunk(level, 3, 0, UUID.randomUUID());
            for (int i = 0; i < 205; i++) { DhPoiServer.demand(session.player, true, 4096); tick(); }
            check(level.chunks.requests.get() == requests, "high MSPT never dispatches another FULL request");
            check(level.chunks.tickets.isEmpty() && prepare().activeCount() == 0,
                    "unheld FULL copy timeout still cleans tickets while MSPT pauses new work");
            check(session.bridge.publishes.get() == 0, "high MSPT also suppresses new DH publications");
        }
    }

    private static void boundedQueueAndNoImplicitGeneration() throws Exception {
        try (DhPoiServerTestSession session = session()) {
            ServerLevel level = session.level;
            for (int i = 0; i < 300; i++) DhPoiServer.prepareChunk(level, i, 0, UUID.randomUUID());
            check(prepare().pendingCount() == 256, "campaign preparation queue is capped at 256");
            check(level.chunks.requests.get() == 0, "offers themselves never synchronously generate");
            tick(); await(() -> level.chunks.requests.get() == 1, "one new request in first tick");
            check(level.chunks.added == 1, "at most one new ticket per tick despite backlog");
        }
        try (DhPoiServerTestSession session = session()) {
            ServerLevel level = session.level;
            DhPoiServer.changed(level, 1, 0); DhPoiServer.changed(level, 2, 0);
            for (int i = 0; i < 40; i++) tick();
            check(level.chunks.requests.get() == 0 && level.chunks.added == 0,
                    "dirty unloaded chunks never authorize arbitrary generation without campaign lease");
            check(session.bridge.publishes.get() == 0, "missing chunks cannot be submitted as fake wrappers");
            level.chunks.complete(1, 0); level.chunks.complete(2, 0);
            level.chunks.loaded.get(new ChunkPos(1, 0).toLong()).light = false;
            for (int i = 0; i < 25; i++) tick();
            await(() -> session.bridge.publishes.get() == 1, "only light-ready loaded edit publication");
            check(session.bridge.lastChunk.getPos().x == 2, "incomplete lighting is deferred");
        }
    }

    private static void lateDhAfterUnsubscribeAndStop() throws Exception {
        try (DhPoiServerTestSession session = session()) {
            ServerLevel level = session.level;
            session.bridge.blockPublication = true;
            level.chunks.complete(0, 0); DhPoiServer.changed(level, 0, 0);
            for (int i = 0; i < 50 && session.bridge.publishes.get() == 0; i++) tick();
            await(() -> session.bridge.entered.getCount() == 0, "foreign publication starts");
            DhPoiUpdate edit = onlyUpdate(worlds().get(level).updates);
            DhPoiPublishHandle handle = edit.handle;
            check(handle != null && !handle.terminal(), "foreign call still running while tick proceeds");
            DhPoiServer.onUnload(new LevelEvent.Unload(level));
            check(worlds().isEmpty() && watches().isEmpty() && prepare().activeCount() == 0,
                    "world unload clears native metadata and leases without awaiting foreign worker");
            check(handle.state() == DhPoiPublishState.CANCELLED, "unload cancels unconfirmed receipt");
            session.bridge.release.countDown(); await(() -> session.bridge.exited.getCount() == 0, "late foreign completion");
            tick();
            check(handle.state() == DhPoiPublishState.CANCELLED && session.bridge.publishes.get() == 1
                    && level.chunks.added == 0 && worlds().isEmpty(), "late DH success cannot resurrect world, tickets or updates");
        }
        try (DhPoiServerTestSession session = session()) {
            ServerLevel level = session.level;
            DhPoiServer.prepareChunk(level, 0, 0, UUID.randomUUID()); tick();
            await(() -> level.chunks.requests.get() == 1, "pre-stop FULL request");
            DhPoiServer.onLogout(new PlayerEvent.PlayerLoggedOutEvent(session.player)); tick();
            check(worlds().isEmpty() && level.chunks.tickets.isEmpty(), "logout cleans last viewer world on next tick");
            check(producer().physicalCount() == 1, "logout never resets generation gate");
            stop();
            check(producer().physicalCount() == 0 && DhPoiServer.tick() == 0, "server stop resets epoch and lifecycle counters");
            level.chunks.complete(0, 0);
            check(worlds().isEmpty() && level.chunks.tickets.isEmpty(), "late previous-server completion cannot restart work");
        }
    }

    private static void preparationFailureAndStopEpoch() throws Exception {
        try (DhPoiServerTestSession session = session()) {
            ServerLevel level = session.level; UUID owner = UUID.randomUUID();
            long failuresBefore = producer().failures;
            DhPoiServer.prepareChunk(level, 0, 0, owner); tick();
            await(() -> level.chunks.requests.get() == 1, "future for controlled failure");
            level.chunks.fail(0, 0);
            await(() -> completedRequest(level, 0, 0), "failure propagates to private preparation receipt");
            tick();
            check(producer().physicalCount() == 0 && level.chunks.tickets.isEmpty()
                    && producer().failures == failuresBefore + 1, "physical failure is observable and retires own ticket");
            check(!DhPoiServer.prepareChunk(level, 0, 0, owner) && prepare().pendingCount() == 0,
                    "failed coordinate cooldown prevents immediate generation retry");
            level.chunks.failAdd = true;
            DhPoiServer.prepareChunk(level, 1, 0, owner); tick(); tick();
            check(producer().physicalCount() == 0 && level.chunks.tickets.isEmpty()
                    && producer().failures == failuresBefore + 2,
                    "ticket creation failure releases permit and becomes observable without a physical request");
            check(level.chunks.requests.get() == 1, "ticket creation failure does not dispatch a FULL worker call");
            RegisterCommandsEvent commands = new RegisterCommandsEvent();
            DhPoiServer.onCommands(commands); CommandSourceStack source = new CommandSourceStack();
            commands.getDispatcher().execute("radar_dhpoi", source);
            check(source.last.contains("submitted_unconfirmed=") && source.last.contains("physical=")
                    && source.last.contains("api="), "diagnostic command exposes honest submission and physical load status");
            config("POI", false); tick();
            check(worlds().isEmpty() && watches().isEmpty() && prepare().pendingCount() == 0,
                    "config off drains scheduler without waiting for budget");
        }
    }

    private static void requestTimeoutRetainsPhysicalPermit() throws Exception {
        try (DhPoiServerTestSession session = session()) {
            config("POI_CONCURRENCY", 1);
            ServerLevel level = session.level; UUID owner = UUID.randomUUID();
            long timeoutsBefore = prepare().timedOut;
            DhPoiServer.prepareChunk(level, 0, 0, owner); tick();
            await(() -> level.chunks.requests.get() == 1, "long-running FULL request");
            for (int i = 0; i < DhGroundObjectPrepareQueue.REQUEST_TICKS + 1; i++) {
                DhPoiServer.demand(session.player, true, 8192);
                DhPoiServer.prepareChunk(level, 0, 0, owner);
                tick();
            }
            check(prepare().timedOut == timeoutsBefore + 1 && level.chunks.tickets.isEmpty()
                    && prepare().activeCount() == 0, "finite request timeout cleans ticket even while owner renews");
            check(producer().physicalCount() == 1 && !level.chunks.future(0, 0).isCancelled(),
                    "request timeout leaves shared physical generation counted until its real completion");
            DhPoiServer.prepareChunk(level, 1, 0, UUID.randomUUID()); tick();
            check(level.chunks.requests.get() == 1, "timeout cannot create replacement work beyond physical limit");
            level.chunks.complete(0, 0);
            await(() -> producerUnchecked().physicalCount() == 0, "timed-out physical request finally settles");
        }
    }

    private static DhPoiServerTestSession session() throws Exception {
        stop(); defaults();
        DhPoiServerTestSession session = new DhPoiServerTestSession();
        field(DhPoiServer.class, "access").set(null, session.access);
        DhPoiServer.demand(session.player, true, 8192);
        await(() -> session.access.ready(session.level), "asynchronous real-world discovery fixture");
        return session;
    }
    private static DhPoiDhAccess adapter(DhPoiServerTestBridge bridge) {
        return new DhPoiDhAccess(bridge, System::nanoTime, 16, TimeUnit.SECONDS.toNanos(5),
                TimeUnit.SECONDS.toNanos(10), TimeUnit.SECONDS.toNanos(1));
    }
    private static DhPoiPublishHandle receipt(DhPoiPublishState state) {
        DhPoiPublishHandle handle = new DhPoiPublishHandle(1); handle.finish(state, "controlled API receipt"); return handle;
    }
    private static void defaults() throws Exception {
        config("POI", true); config("POI_RADIUS", 8192); config("POI_CONCURRENCY", 2); config("POI_MSPT", 35);
    }
    private static void config(String name, Object value) throws Exception {
        Object target = field(DhConfig.class, name).get(null);
        if (target instanceof ForgeConfigSpec.IntValue number) number.set((Integer) value);
        else ((ForgeConfigSpec.BooleanValue) target).set((Boolean) value);
    }
    private static void tick() { DhPoiServer.onTick(END); }
    static void stop() { DhPoiServer.onStopped(new ServerStoppedEvent()); }
    private static Field field(Class<?> type, String name) throws Exception {
        Field field = type.getDeclaredField(name); field.setAccessible(true); return field;
    }
    @SuppressWarnings("unchecked") private static Map<ServerLevel, DhPoiWorld> worlds() throws Exception {
        return (Map<ServerLevel, DhPoiWorld>) field(DhPoiServer.class, "WORLDS").get(null);
    }
    @SuppressWarnings("unchecked") private static Map<ServerPlayer, DhPoiWatch> watches() throws Exception {
        return (Map<ServerPlayer, DhPoiWatch>) field(DhPoiServer.class, "WATCHES").get(null);
    }
    @SuppressWarnings("unchecked") private static DhGroundObjectPrepareQueue<DhPoiWorld> prepare() throws Exception {
        return (DhGroundObjectPrepareQueue<DhPoiWorld>) field(DhPoiServer.class, "PREPARE").get(null);
    }
    private static DhPoiPrepareBackend producer() throws Exception {
        return (DhPoiPrepareBackend) field(DhPoiServer.class, "PRODUCER").get(null);
    }
    private static DhPoiPrepareBackend producerUnchecked() {
        try { return producer(); } catch (Exception failure) { throw new AssertionError(failure); }
    }
    @SuppressWarnings("unchecked") private static boolean completedRequest(ServerLevel level, int x, int z) {
        try {
            Map<Long, DhPoiChunkRequest> active = (Map<Long, DhPoiChunkRequest>) field(DhPoiPrepareBackend.class, "active").get(producer());
            for (DhPoiChunkRequest request : active.values())
                if (request.world.level == level && request.x == x && request.z == z) return request.result.isDone();
            return false;
        } catch (Exception failure) { throw new AssertionError(failure); }
    }
    @SuppressWarnings("unchecked") private static DhPoiUpdate onlyUpdate(DhPoiUpdates updates) throws Exception {
        return ((Map<Long, DhPoiUpdate>) field(DhPoiUpdates.class, "edits").get(updates)).values().iterator().next();
    }
    private static void await(BooleanSupplier predicate, String detail) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        while (!predicate.getAsBoolean()) {
            if (System.nanoTime() >= deadline) throw new AssertionError("Timed out: " + detail);
            Thread.sleep(1);
        }
    }
    private static void check(boolean condition, String detail) {
        checks++; if (!condition) throw new AssertionError(detail);
    }
}

final class DhPoiServerTestSession implements AutoCloseable {
    final ServerLevel level = new ServerLevel("test-world");
    final ServerPlayer player = new ServerPlayer(level);
    final DhPoiServerTestBridge bridge = new DhPoiServerTestBridge();
    final DhPoiDhAccess access = new DhPoiDhAccess(bridge, System::nanoTime, 16,
            TimeUnit.SECONDS.toNanos(5), TimeUnit.SECONDS.toNanos(10), TimeUnit.SECONDS.toNanos(1));
    @Override public void close() {
        bridge.release.countDown(); DhPoiServerTest.stop(); access.close();
        level.chunks.futures.values().forEach(future -> future.completeExceptionally(new IllegalStateException("fixture teardown")));
    }
}

final class DhPoiServerTestBridge implements DhPoiDhBridge {
    final AtomicInteger publishes = new AtomicInteger();
    final CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1), exited = new CountDownLatch(1);
    volatile boolean blockPublication;
    volatile LevelChunk lastChunk;
    @Override public DhPoiDhContext select(ServerLevel level) { return new DhPoiDhContext(this, this, level); }
    @Override public DhPoiDhReply publish(DhPoiDhContext context, ServerLevel level, LevelChunk chunk) {
        lastChunk = chunk; publishes.incrementAndGet();
        if (blockPublication) {
            entered.countDown();
            for (;;) {
                try { release.await(); break; } catch (InterruptedException ignored) { /* model uncooperative foreign code */ }
            }
            exited.countDown();
        }
        return new DhPoiDhReply(true, "submitted, visibility unconfirmed");
    }
}
