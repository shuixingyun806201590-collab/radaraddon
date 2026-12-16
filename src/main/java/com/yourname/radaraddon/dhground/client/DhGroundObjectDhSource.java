package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundMemoryGuard;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.dhground.DhGroundConfig;
import com.yourname.radaraddon.dhground.DhGroundObjectChunk;
import com.yourname.radaraddon.dhground.DhGroundObjectDhAccess;
import com.yourname.radaraddon.dhground.DhGroundObjectDhContext;
import com.yourname.radaraddon.dhground.DhGroundObjectReadGate;
import com.yourname.radaraddon.dhground.DhGroundObjectReadTask;
import com.yourname.radaraddon.dhground.DhGroundObjectScan;
import static com.yourname.radaraddon.dhground.client.DhGroundObjectClient.FLIGHT;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;

/** Read-only complete-column imports from DH; one bounded worker, one cache per batch, no render-thread terrain IO. */
public final class DhGroundObjectDhSource {
    private static final int MAX_COOLDOWN = 8192, BATCH = 16, MISS_TICKS = 200;
    private static final long TIMEOUT_NANOS = 2_000_000_000L;
    private static final DhGroundObjectReadGate READER = new DhGroundObjectReadGate("radaraddon-objects-dh-client");
    private static final DhGroundObjectScan NEAR = new DhGroundObjectScan(), FAR = new DhGroundObjectScan();
    private static final LinkedHashMap<Long, Long> cooldown = new LinkedHashMap<>();
    private static final java.util.ArrayDeque<DhGroundObjectDhPrepared> ready = new java.util.ArrayDeque<>();
    private static final DhGroundObjectApproach approach = new DhGroundObjectApproach();
    private static long retryChunks, recovered, lastReadNs, held;
    private static ClientLevel world;
    private static Object connection;
    private static DhGroundObjectDhContext context;
    private static DhGroundObjectDhWork active;
    private static long epoch, tick, nextProbe, resumeAt, imports, misses, rejected, timeouts, failures, warnedAt = Long.MIN_VALUE;
    private static int anchorX, anchorZ, radius, turns;
    private static boolean positioned;
    private DhGroundObjectDhSource() {}

    public static void tick(ClientLevel expectedWorld, Object expectedConnection, Vec3 camera, int requestedRadius) {
        Minecraft mc = Minecraft.getInstance();
        if (!mc.isSameThread()) return;
        if (expectedWorld != world || expectedConnection != connection) {
            clear(); world = expectedWorld; connection = expectedConnection;
        }
        tick++;
        if (!DhGroundConfig.meshObjectsDhImport() || world == null || connection == null || camera == null
                || !VS2ReflectionHelper.isLiveMinecraftLevel(world) || !Double.isFinite(camera.x) || !Double.isFinite(camera.z)) {
            cancel(); ready.clear(); context = null; DhGroundObjectRoofs.clear(); return;
        }
        int cx = (int) Math.floor(camera.x / 16), cz = (int) Math.floor(camera.z / 16);
        int boundedRadius = Math.max(256, Math.min(4096, requestedRadius));
        if (Math.abs((long) cx) > 1_875_000 || Math.abs((long) cz) > 1_875_000
                || VS2ReflectionHelper.isShipyardClaimChunk(world, cx, cz)) { cancel(); DhGroundObjectRoofs.clear(); return; }
        if (!positioned || boundedRadius != radius || Math.abs((long) cx - anchorX) >= 8 || Math.abs((long) cz - anchorZ) >= 8) {
            anchorX = cx; anchorZ = cz; radius = boundedRadius; positioned = true;
            int pages = (radius + 63) / 64 + 1;
            NEAR.reset(cx >> 2, cz >> 2, Math.min(8, pages));
            FAR.reset(cx >> 2, cz >> 2, pages);
        }
        DhGroundObjectRoofs.position(camera, radius, tick);
        if (active != null) finish();
        long now = System.nanoTime();
        int pressure = DhGroundMemoryGuard.pressure();
        boolean slow = DhGroundMemoryGuard.slow(now);
        if (pressure != 0 || slow) DhGroundObjectRoofs.hold();
        // Keep the bounded handoff queue for revalidation after recovery.
        if (DhGroundMemoryGuard.critical()) { held++; return; }
        if (!ready.isEmpty() && (context == null || tick >= nextProbe)) {
            var live = select();
            if (live == null || context == null || live.wrapper() != context.wrapper()
                    || live.repository() != context.repository()) ready.clear();
            DhGroundObjectRoofs.context(live);
            context = live; nextProbe = tick + (context == null ? 100 : 200);
        }
        boolean limited = DhGroundUploadPacer.limitedDh(DhGroundFrameClock.lastWhole(), DhGroundFrameClock.wholeMedian());
        // The worker now prepares the expensive coarse samples. Spend the same time
        // budget on a contiguous page so successive ticks do not invalidate half-built meshes.
        boolean flying = FLIGHT.moving();
        int allowance = slow ? 2 : pressure != 0 ? 4 : limited && !flying ? 6 : BATCH;
        long until = System.nanoTime() + (limited ? 180_000L : 450_000L);
        while (!ready.isEmpty() && allowance-- > 0 && System.nanoTime() < until) {
            DhGroundObjectDhPrepared result = ready.removeFirst();
            DhGroundObjectChunk chunk = result.chunk();
            if (DhGroundObjectScan.within(chunk.chunkX, chunk.chunkZ, camera.x, camera.z, radius)
                    && DhGroundObjectClient.acceptImported(world, connection, chunk, result.coarse())) imports++;
            else rejected++;
        }
        // Overlap one worker read with consumption. One queued page plus
        // its successor at most, preserving the 180/450 us handoff deadline.
        if (active != null || READER.physicallyBusy() || tick < resumeAt) return;
        if (lastReadNs != 0 && now - lastReadNs < DhGroundMemoryGuard.readSpacing(pressure, slow, limited)) {
            held++;
            return;
        }
        var supply = DhGroundObjectRoofs.SUPPLY;
        if (lastReadNs != 0 && supply.pause(flying, now - lastReadNs)) return;
        boolean deferFull = ready.size() > (flying ? BATCH : limited ? 2 : 8);
        if (deferFull && !flying) return;
        if (tick >= nextProbe || context == null) {
            if (tick < nextProbe) return;
            context = select(); nextProbe = tick + (context == null ? 100 : 200);
        }
        DhGroundObjectRoofs.context(context);
        if (context == null) return;
        // One full page at most. An independent roof allowance can still fill
        // the forward strip while the client consumes a previous full page.
        List<Long> keys = new ArrayList<>(BATCH);
        // Count opportunities, not skipped candidates. Reserve every fourth
        // opportunity for near/far coverage. A covered first choice must not send
        // the other three attempts straight back underneath a moving player.
        if (!deferFull) turns++;
        boolean rereading = false, guided = false;
        long fullPage = DhGroundObjectSupply.NONE;
        for (int tries = 0; !deferFull && tries < 4 && keys.isEmpty(); tries++) {
            long page = tries == 0 && flying && (turns & 3) == 2 && supply.retry(approach.backingOff())
                    ? approach.take(FLIGHT, turns, tick, MISS_TICKS) : DhGroundObjectApproach.NONE;
            rereading = page != DhGroundObjectApproach.NONE;
            int confirmed = 0;
            if (!rereading && tries == 0 && flying && (turns & 3) == 1) {
                page = supply.choose(FLIGHT, camera.x, camera.z, tick);
                if (page != DhGroundObjectSupply.NONE) confirmed = supply.mask(page);
            }
            if (!rereading && confirmed == 0) {
                // Prefer an unread near page when distant data is consistently
                // absent. All cooldown, ownership, distance and VS checks apply.
                if (tries == 0 && (turns & 3) == 2 && approach.backingOff() && flying && radius >= 320)
                    page = FLIGHT.nearPage(turns);
                else page = FLIGHT.candidate(radius, NEAR, FAR, turns, tries);
            }
            if (supply.empty(page, tick)) continue;
            int ox = DhGroundObjectChunk.x(page) << 2, oz = DhGroundObjectChunk.z(page) << 2;
            for (int i = 0; i < BATCH; i++) {
                int x = ox + (i >> 2), z = oz + (i & 3);
                long key = DhGroundObjectChunk.key(x, z);
                long untilTick = cooldown.getOrDefault(key, Long.MIN_VALUE);
                if (confirmed != 0) {
                    // Only fresh roof evidence can shorten a previous miss.
                    if ((confirmed & (1 << i)) == 0 || untilTick > tick + MISS_TICKS - 6) continue;
                } else if (rereading ? !approach.selected(i, untilTick, MISS_TICKS) : untilTick > tick) continue;
                if (!DhGroundObjectScan.within(x, z, camera.x, camera.z, radius)
                        || DhGroundObjectClient.hasObserved(x, z)
                        || VS2ReflectionHelper.isShipyardClaimChunk(world, x, z)) continue;
                keys.add(key);
            }
            if (!keys.isEmpty()) {
                guided = confirmed != 0;
                if (keys.size() == BATCH) fullPage = page;
            }
        }
        var roofs = DhGroundObjectRoofs.plan(world, context, FLIGHT,
                DhGroundMemoryGuard.previewQuota(pressure, slow, limited), fullPage);
        if (keys.isEmpty() && roofs == null) return;
        // During a 2/4-chunk handoff the original x-major traversal can leave
        // the entire flight line for the last tick. Both readers keep key order.
        if (flying && (pressure != 0 || slow || limited))
            supply.firstOnRoute(keys, FLIGHT, camera.x, camera.z);
        DhGroundObjectDhContext captured = context;
        List<Long> immutableKeys = List.copyOf(keys);
        long revision = tick;
        DhGroundObjectReadTask<List<DhGroundObjectDhPrepared>> read = READER.start(() -> {
            List<DhGroundObjectDhPrepared> prepared = new ArrayList<>(BATCH);
            for (var chunk : captured.access().readBatch(captured, immutableKeys, revision)) {
                if (Thread.currentThread().isInterrupted()) break;
                prepared.add(new DhGroundObjectDhPrepared(chunk, new DhGroundObjectCoarseChunk(chunk, false)));
            }
            // Bound speculative work independently. Never open a second DH reader or
            // retain the cache across pages. The normal read always has priority.
            if (roofs != null) roofs.read(captured);
            return prepared;
        });
        if (read != null) {
            lastReadNs = now;
            if (guided) supply.preferred++;
            active = new DhGroundObjectDhWork(world, connection, epoch, captured, immutableKeys, rereading, guided, roofs, read);
        }
    }

    static boolean hasData() { return world != null || active != null || !ready.isEmpty(); }

    private static DhGroundObjectDhContext select() {
        DhGroundObjectDhAccess access = DhGroundObjectDhAccess.optional();
        if (access == null) return null;
        Minecraft mc = Minecraft.getInstance();
        // The integrated fallback is the exact currently running server's same-dimension Level, never a name match.
        Object alternate = mc.getSingleplayerServer() == null ? null : mc.getSingleplayerServer().getLevel(world.dimension());
        return access.select(world, alternate, world.getMinBuildHeight(), world.getMaxBuildHeight());
    }

    private static void finish() {
        DhGroundObjectDhWork work = active;
        if (!work.read.result.isDone() && !work.read.expired(System.nanoTime(), TIMEOUT_NANOS)) return;
        active = null;
        for (long key : work.keys) remember(key, tick + MISS_TICKS);
        if (work.read.expired(System.nanoTime(), TIMEOUT_NANOS)) { work.read.cancel(); timeouts++; resumeAt = tick + 20; return; }
        if (work.world != world || work.connection != connection || work.epoch != epoch) { rejected++; return; }
        // Same live world can receive a new keyed DH wrapper: refuse data tied to the old handle.
        DhGroundObjectDhContext current = select();
        if (current == null || current.wrapper() != work.context.wrapper() || current.repository() != work.context.repository()) {
            rejected++; ready.clear(); context = current; DhGroundObjectRoofs.context(current); return;
        }
        try {
            List<DhGroundObjectDhPrepared> data = work.read.result.getNow(List.of());
            misses += work.keys.size() - data.size();
            if (!work.keys.isEmpty()) DhGroundObjectRoofs.SUPPLY.fullResult(!data.isEmpty());
            if (work.guided) {
                DhGroundObjectRoofs.SUPPLY.upgrades += data.size();
                DhGroundObjectRoofs.SUPPLY.upgradeKeys += work.keys.size();
            }
            if (work.rereading) {
                retryChunks += work.keys.size();
                recovered += data.size();
                approach.result(!data.isEmpty());
            } else if (data.size() < work.keys.size() && FLIGHT.moving()) {
                int px = DhGroundObjectChunk.x(work.keys.get(0)) >> 2;
                int pz = DhGroundObjectChunk.z(work.keys.get(0)) >> 2;
                if (FLIGHT.distantPage(px, pz)) {
                    int mask = 0;
                    for (long key : work.keys) mask |= bit(DhGroundObjectChunk.x(key), DhGroundObjectChunk.z(key));
                    for (var result : data) mask &= ~bit(result.chunk().chunkX, result.chunk().chunkZ);
                    approach.remember(DhGroundObjectChunk.key(px, pz), mask, tick);
                }
            }
            ready.addAll(data);
            DhGroundObjectRoofs.accept(work.roofs, current);
        } catch (RuntimeException failure) {
            failures++; resumeAt = tick + 20;
            if (warnedAt == Long.MIN_VALUE || tick - warnedAt >= 200) {
                warnedAt = tick; RadarAddonMod.LOGGER.warn("FarMesh DH import kept prior complete data", failure);
            }
        }
    }
    private static int bit(int x, int z) { return 1 << ((x & 3) * 4 + (z & 3)); }
    private static void remember(long key, long until) {
        cooldown.remove(key); cooldown.put(key, until);
        while (cooldown.size() > MAX_COOLDOWN) { var it = cooldown.entrySet().iterator(); it.next(); it.remove(); }
    }
    private static void cancel() { if (active != null) { active.read.cancel(); active = null; } }
    public static void clear() {
        epoch++; cancel(); world = null; connection = null; context = null; positioned = false;
        cooldown.clear(); ready.clear(); nextProbe = resumeAt = 0;
        DhGroundObjectRoofs.clear();
        approach.clear(); retryChunks = recovered = 0;
        turns = 0;
        lastReadNs = held = 0;
        imports = misses = rejected = failures = timeouts = 0;
    }
    public static String status() {
        return "dhImport=" + imports + " miss=" + misses + " stale=" + rejected + " timeout=" + timeouts
                + " failure=" + failures + " busy=" + READER.physicallyBusy() + " api=" + DhGroundObjectDhAccess.status()
                + " dhLevel=" + (context == null ? "none" : context.minY() + ".." + context.maxY()) + " ready=" + ready.size() + " recovered=" + recovered + "/" + retryChunks
                + " readHeld=" + held + " retryBackoff=" + approach.backingOff() + " retrySkips=" + approach.skipped()
                + DhGroundObjectDhAccess.pageStatus() + DhGroundObjectRoofs.status();
    }
}
