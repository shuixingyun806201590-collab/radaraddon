package com.yourname.radaraddon.dhground;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.world.FlightVisualBudget;
import com.yourname.radaraddon.world.FlightWorkPressure;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.worldgen.continent.WonderLayout;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.PacketDistributor;

/** Bounded observed data plus a separately budgeted real-world producer; coordinates derive only from server-validated subscriptions. */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class DhGroundObjectServer {
    private static final int MAX_WORLDS = 8, MAX_WATCHERS = 64, LOOKUPS = 64;
    private static final int BYTES_PER_TICK = 512 * 1024, BYTES_PER_PLAYER_TICK = 384 * 1024;
    private static final long CAPTURE_NANOS = 2_000_000L, SERVICE_NANOS = 3_000_000L;
    private static final Map<ServerLevel, DhGroundObjectWorld> WORLDS = new IdentityHashMap<>();
    private static final Map<ServerPlayer, DhGroundObjectWatch> WATCHES = new LinkedHashMap<>();
    private static final AtomicLong EPOCH = new AtomicLong(System.nanoTime() & Long.MAX_VALUE);
    private static final DhGroundObjectPrepareMinecraft PRODUCER = new DhGroundObjectPrepareMinecraft();
    private static final DhGroundObjectPrepareQueue<DhGroundObjectWorld> PREPARE = new DhGroundObjectPrepareQueue<>(PRODUCER);
    private static long tick, packets, bytes, previews, readyPreviews;
    private static int scanCursor, sendCursor, worldCursor, prepareCursor;
    private static boolean wasMoving;
    private static final ArrayList<DhGroundObjectWatch> interests = new ArrayList<>(MAX_WATCHERS);

    private static double pendingScore(DhGroundObjectPrepareKey<DhGroundObjectWorld> key) {
        double best = Double.POSITIVE_INFINITY;
        for (int i = 0; i < interests.size(); i++) {
            var w = interests.get(i);
            if (w.world == key.world() && w.within(key.x(), key.z()))
                best = Math.min(best, w.preparationScore(key.x(), key.z()));
        }
        return best;
    }

    private static void refreshQueue() {
        boolean moving = false;
        for (var w : WATCHES.values()) if (w.moving()) { moving = true; break; }
        if (moving || wasMoving) {
            // The position pass has already removed expired/fake worlds.
            interests.addAll(WATCHES.values());
            try { PREPARE.refreshPriorities(tick, DhGroundObjectServer::pendingScore); }
            finally { interests.clear(); }
        }
        wasMoving = moving;
    }
    private DhGroundObjectServer() {}

    public static void demand(ServerPlayer player, boolean enabled, int radius, long subscription) {
        // FakeLevel check comes before any server/chunk/VS API.
        if (!(player.level() instanceof ServerLevel level) || !VS2ReflectionHelper.isLiveMinecraftLevel(level)
                || !level.getServer().isSameThread()) return;
        if (!enabled || !DhGroundConfig.server() || !DhGroundConfig.meshObjects()) { WATCHES.remove(player); return; }
        if (radius < 256 || radius > 4096 || subscription < 0) return;
        DhGroundObjectWatch old = WATCHES.get(player);
        if (old != null && old.world.level != level) { WATCHES.remove(player); old = null; }
        if (old == null && WATCHES.size() >= MAX_WATCHERS) return;
        DhGroundObjectWorld world = WORLDS.get(level);
        if (world == null) {
            if (WORLDS.size() >= MAX_WORLDS) return;
            long epoch = EPOCH.incrementAndGet();
            String dimension = level.dimension().location().toString();
            String directory = Base64.getUrlEncoder().withoutPadding().encodeToString(dimension.getBytes(StandardCharsets.UTF_8));
            Path dir = level.getServer().getWorldPath(LevelResource.ROOT).resolve("radaraddon_farmesh").resolve("objects").resolve(directory);
            // Revision of material/occupancy semantics. Bump this constant if those rules change.
            long stamp = (((level.getSeed() * 31 + dimension.hashCode()) * 31 + level.getMinBuildHeight()) * 31 + level.getHeight()) * 31 + 3;
            DhGroundObjectStore store = new DhGroundObjectStore(dir, stamp, epoch, RadarAddonMod.LOGGER::warn);
            world = new DhGroundObjectWorld(level, store, epoch, tick);
            WORLDS.put(level, world);
        }
        int requested = Math.min(radius, DhGroundConfig.meshObjectsRadius());
        if (old == null) WATCHES.put(player, new DhGroundObjectWatch(player, world, requested, subscription, tick));
        else old.requestRenew(requested, subscription, tick);
        world.lastWanted = tick;
    }

    private static boolean position(DhGroundObjectWatch watch) {
        ServerPlayer player = watch.player;
        if (player.isRemoved() || player.connection == null || player.level() != watch.world.level || tick > watch.expires
                || !VS2ReflectionHelper.isLiveMinecraftLevel(watch.world.level)) return false;
        if (watch.positionAt == tick) return true;
        double x = player.getX(), z = player.getZ();
        Vec3 ship = com.yourname.radaraddon.vs2.VsPhysics.worldPos(com.yourname.radaraddon.vs2.VsPhysics.entityShip(player));
        if (ship != null) { x = ship.x; z = ship.z; }
        if (!Double.isFinite(x) || !Double.isFinite(z) || Math.abs(x) > 30_000_000 || Math.abs(z) > 30_000_000
                || VS2ReflectionHelper.isShipyardClaimChunk(watch.world.level, (int) Math.floor(x / 16), (int) Math.floor(z / 16))) return false;
        watch.position(x, z, watch.world.level.getServer().getPlayerList().getViewDistance() + 2);
        watch.positionAt = tick; watch.world.lastWanted = tick;
        return true;
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        tick++;
        if (!DhGroundConfig.server() || !DhGroundConfig.meshObjects()) { closeAll(); return; }
        for (Iterator<DhGroundObjectWatch> i = WATCHES.values().iterator(); i.hasNext();) {
            DhGroundObjectWatch w = i.next(); w.sentThisTick = 0;
            w.applyQueuedRenew(tick);
            if (!position(w)) i.remove();
        }
        if (tick % 200 == 0) for (Iterator<DhGroundObjectWorld> i = WORLDS.values().iterator(); i.hasNext();) {
            DhGroundObjectWorld w = i.next();
            if (tick - w.lastWanted > 1200) { PREPARE.closeWorld(w); w.store.close(); i.remove(); }
        }
        if ((tick & 3L) == 0) refreshQueue();
        PRODUCER.tick(tick);
        // Legacy FarMesh object generation uses the same private FULL-request queue.
        // Lower admission, not its active-request lifecycle/leases/capture cleanup.
        int flightLoad = FlightWorkPressure.level();
        boolean lowFlight = FlightWorkPressure.active() || flightLoad != 0;
        boolean integrated = !event.getServer().isDedicatedServer();
        int memory = integrated ? DhGroundMemoryGuard.pressure() : 0;
        long nowForPacing = System.nanoTime();
        int terrainPressure = integrated ? Math.max(com.yourname.radaraddon.world.TerrainPacing.integrated(nowForPacing),
                com.yourname.radaraddon.world.FlightFramePressure.recent(nowForPacing)) : 0;
        boolean yieldVisual = DhGroundObjectPrepareQueue.yieldNewTerrain(tick, memory, Math.max(flightLoad, terrainPressure));
        PREPARE.tick(tick,
                FlightVisualBudget.concurrency(DhGroundConfig.meshObjectsGenerationConcurrency(), lowFlight),
                FlightVisualBudget.maxMspt(DhGroundConfig.meshObjectsGenerationMaxMspt(), lowFlight, tick, 100), 1, yieldVisual);
        if (WATCHES.isEmpty()) return;
        long started = System.nanoTime(), deadline = started + SERVICE_NANOS;
        List<DhGroundObjectWatch> watches = new ArrayList<>(WATCHES.values());
        LinkedHashSet<DhGroundObjectWorld> wantedWorlds = new LinkedHashSet<>();
        for (DhGroundObjectWatch w : watches) wantedWorlds.add(w.world);
        List<DhGroundObjectWorld> worlds = new ArrayList<>(wantedWorlds);
        // One selected world, one deadline, at most one same-tick copy attempt across the entire server.
        DhGroundObjectWorld selected = worlds.get(Math.floorMod(worldCursor++, worlds.size()));
        selected.store.tick(selected.level, tick, started + CAPTURE_NANOS);
        if (tick % DhGroundConfig.meshObjectsPrepareIntervalTicks() == 0) {
            // Advance independently so a shared factor of interval and world count cannot starve dimensions.
            DhGroundObjectWorld pendingWorld = worlds.get(Math.floorMod(prepareCursor++, worlds.size()));
            boolean generate = DhGroundConfig.meshObjectsGenerate();
            WonderLayout wonderLayout = generate && DhGroundConfig.meshObjectsGenerateWonderOnly()
                    ? WonderLayout.forLevel(pendingWorld.level) : null;
            for (long key : pendingWorld.store.drainMissing(32)) {
                if (!generate) continue;
                int cx = DhGroundObjectChunk.x(key), cz = DhGroundObjectChunk.z(key);
                if (wonderLayout != null && !wonderLayout.overlapsChunk(cx, cz, 32)) continue;
                if (pendingWorld.level.getChunkSource().getChunkNow(cx, cz) == null)
                    PREPARE.offer(pendingWorld, cx, cz, priority(pendingWorld, cx, cz), tick, null);
            }
        }
        for (DhGroundObjectChunk chunk : selected.store.drain(4))
            for (DhGroundObjectWatch w : watches) if (w.world == selected) w.offer(chunk);

        if (tick % 400 == 0 && RadarAddonMod.LOGGER.isDebugEnabled()) RadarAddonMod.LOGGER.debug("[FarMeshPrepare] queued={} active={} readyTotal={} deferred={} failed={} pressure={} yielding={} previews={} sent={} repriced={} outside={}{}",
                PREPARE.pendingCount(), PREPARE.activeCount(), PREPARE.completed, PREPARE.deferred, PREPARE.failed,
                PREPARE.pressureTicks, yieldVisual, previews, packets, PREPARE.repriced, PREPARE.outside, PRODUCER.status() + selected.timing.status()
                        + " prepareTimeout=" + PREPARE.timedOut + " copyRejected=" + selected.store.copyRejected
                        + " readyCopies=" + selected.store.readyCopies + " overlapped=" + selected.store.overlapped
                        + " readyPreviews=" + readyPreviews);
        int allowance = BYTES_PER_TICK;
        // Round-robin peers; multiple small records may fit, but a maximum-size 258 KiB material/light chunk is never starved by a smaller cap.
        for (int n = 0; n < watches.size() * 4 && allowance > 512 && System.nanoTime() < deadline; n++) {
            DhGroundObjectWatch w = watches.get(Math.floorMod(sendCursor++, watches.size()));
            DhGroundObjectChunk chunk = w.take(Math.min(allowance, BYTES_PER_PLAYER_TICK - w.sentThisTick));
            if (chunk == null || !w.within(chunk.chunkX, chunk.chunkZ)) continue;
            send(w, chunk);
            int size = DhGroundObjectWatch.wireBytes(chunk); allowance -= size; bytes += size; packets++;
            w.delivered(chunk);
        }
        // Sending precedes discovery, so a slow scan cannot indefinitely starve already prepared updates.
        // Preview is expendable. Reserve the original capture, delivery and scan time limits.
        if (memory == 2) return;
        long surfaceTime = lowFlight ? 200_000L : 500_000L;
        int surfaceChecks = lowFlight ? 2 : 6;
        // A just-copied road or roof can travel at revision zero while its full
        // palette builds. Reuse a normal lookup and the same per-tick surface budget.
        long candidate = memory == 0 ? selected.store.previewCandidate(tick) : Long.MIN_VALUE;
        for (int n = 0; n < LOOKUPS && System.nanoTime() < deadline; n++) {
            DhGroundObjectWatch w = watches.get(Math.floorMod(scanCursor++, watches.size()));
            boolean early = candidate != Long.MIN_VALUE && w.world == selected && w.moving()
                    && w.within(DhGroundObjectChunk.x(candidate), DhGroundObjectChunk.z(candidate));
            long key = early ? candidate : w.next();
            if (early) candidate = Long.MIN_VALUE;
            int cx = DhGroundObjectChunk.x(key), cz = DhGroundObjectChunk.z(key);
            if (!w.within(cx, cz)) continue;
            DhGroundObjectChunk available = w.world.store.get(cx, cz);
            if (available != null) w.offer(available);
            w.world.store.request(cx, cz, tick);
            if (available != null || surfaceTime <= 0 || surfaceChecks == 0 || w.sent.containsKey(key)
                    || w.pending.containsKey(key) || w.pending.size() >= 32 || w.world.nextSurface.get(key) > tick) continue;
            long begin = System.nanoTime();
            // An unloaded point must not consume one of the two actual preview
            // captures or enter the 40-tick rejection cache. Never acquire here.
            if (w.world.level.getChunkSource().getChunkNow(cx, cz) == null) {
                surfaceTime -= System.nanoTime() - begin;
                continue;
            }
            surfaceChecks--;
            var next = w.world.nextSurface;
            next.putAndMoveToLast(key, tick + 40);
            if (next.size() > 4096) next.removeFirstLong();
            if (wanted(w.world, cx, cz)) {
                var preview = w.world.surface.sample(w.world.level, cx, cz, Math.min(deadline, begin + surfaceTime));
                if (preview != null) {
                    previews++;
                    if (early) readyPreviews++;
                    for (var peer : watches) if (peer.world == w.world && peer.pending.size() < 32) peer.offer(preview);
                }
            }
            surfaceTime -= System.nanoTime() - begin;
        }
    }

    private static void send(DhGroundObjectWatch w, DhGroundObjectChunk chunk) {
        DhGroundNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> w.player),
                new DhGroundObjectPacket(w.world.level.dimension().location().toString(), w.world.epoch, w.subscription, chunk));
    }

    /** True only when the requested footprint fits completely inside one live, server-validated subscription. */
    public static boolean observes(ServerLevel level, double x, double z, double extent) {
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(level) || !level.getServer().isSameThread()
                || !Double.isFinite(x) || !Double.isFinite(z) || !Double.isFinite(extent) || extent < 0) return false;
        DhGroundObjectWorld world = WORLDS.get(level);
        if (world == null || !DhGroundConfig.server() || !DhGroundConfig.meshObjects()) return false;
        for (DhGroundObjectWatch watch : WATCHES.values()) if (watch.world == world && position(watch)
                && Math.hypot(x - watch.x, z - watch.z) + extent <= watch.radius) return true;
        return false;
    }

    static boolean wanted(DhGroundObjectWorld world, int cx, int cz) {
        if (world == null || WORLDS.get(world.level) != world || !VS2ReflectionHelper.isLiveMinecraftLevel(world.level)
                || !world.level.getServer().isSameThread() || Math.abs((long) cx) > 1_875_000 || Math.abs((long) cz) > 1_875_000
                || !world.level.getWorldBorder().isWithinBounds(new net.minecraft.world.level.ChunkPos(cx, cz))
                || VS2ReflectionHelper.isShipyardClaimChunk(world.level, cx, cz)) return false;
        for (DhGroundObjectWatch watch : WATCHES.values())
            if (watch.world == world && position(watch) && watch.within(cx, cz)) return true;
        return false;
    }
    private static double priority(DhGroundObjectWorld world, int cx, int cz) {
        double best = Double.MAX_VALUE;
        for (DhGroundObjectWatch watch : WATCHES.values()) if (watch.world == world && position(watch) && watch.within(cx, cz)) {
            best = Math.min(best, watch.preparationScore(cx, cz));
        }
        return best;
    }

    /** Renew at least every 20 ticks. True requires a real FULL chunk and an established private non-ticking lease. */
    public static boolean prepareChunk(ServerLevel level, int cx, int cz, UUID owner) {
        if (owner == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level) || !level.getServer().isSameThread()) return false;
        DhGroundObjectWorld world = WORLDS.get(level);
        if (world == null || !DhGroundConfig.meshObjectsGenerate() || !wanted(world, cx, cz)) return false;
        boolean accepted = PREPARE.offer(world, cx, cz, priority(world, cx, cz), tick, owner);
        return accepted && PREPARE.holdsReady(world, cx, cz, owner, tick) && level.getChunkSource().getChunkNow(cx, cz) != null;
    }
    public static void releasePrepared(ServerLevel level, int cx, int cz, UUID owner) {
        if (owner == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level) || !level.getServer().isSameThread()) return;
        DhGroundObjectWorld world = WORLDS.get(level);
        if (world != null) PREPARE.releaseOwner(world, cx, cz, owner);
    }
    /** A completed city edit must supersede earlier terrain/DH snapshots before the next background refresh. */
    public static void changed(ServerLevel level, int cx, int cz) {
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(level) || !level.getServer().isSameThread()) return;
        DhGroundObjectWorld world = WORLDS.get(level);
        if (world != null && wanted(world, cx, cz)) world.store.changed(cx, cz, tick);
    }

    private static void dirty(Object access, int cx, int cz) {
        if (!(access instanceof ServerLevel level) || !VS2ReflectionHelper.isLiveMinecraftLevel(level)
                || !level.getServer().isSameThread()) return;
        DhGroundObjectWorld w = WORLDS.get(level);
        if (w != null) for (DhGroundObjectWatch watch : WATCHES.values())
            if (watch.world == w && watch.within(cx, cz)) { w.store.dirty(cx, cz); break; }
    }
    private static void edited(Object access, int cx, int cz) {
        if (access instanceof ServerLevel level) changed(level, cx, cz);
    }
    @SubscribeEvent public static void onPlace(BlockEvent.EntityPlaceEvent e) { edited(e.getLevel(), e.getPos().getX() >> 4, e.getPos().getZ() >> 4); }
    @SubscribeEvent public static void onBreak(BlockEvent.BreakEvent e) { edited(e.getLevel(), e.getPos().getX() >> 4, e.getPos().getZ() >> 4); }
    @SubscribeEvent public static void onFluid(BlockEvent.FluidPlaceBlockEvent e) { edited(e.getLevel(), e.getPos().getX() >> 4, e.getPos().getZ() >> 4); }
    @SubscribeEvent public static void onLoad(ChunkEvent.Load e) { dirty(e.getLevel(), e.getChunk().getPos().x, e.getChunk().getPos().z); }
    @SubscribeEvent public static void onLogout(PlayerEvent.PlayerLoggedOutEvent e) { if (e.getEntity() instanceof ServerPlayer player) WATCHES.remove(player); }
    @SubscribeEvent public static void onLevelUnload(LevelEvent.Unload e) {
        if (!(e.getLevel() instanceof ServerLevel level) || !VS2ReflectionHelper.isLiveMinecraftLevel(level)
                || !level.getServer().isSameThread()) return;
        DhGroundObjectWorld w = WORLDS.remove(level);
        if (w != null) { WATCHES.values().removeIf(watch -> watch.world == w); PREPARE.closeWorld(w); w.store.close(); }
    }
    @SubscribeEvent public static void onStopped(ServerStoppedEvent e) { closeAll(); PRODUCER.stopped(); tick = packets = bytes = previews = readyPreviews = 0; }
    private static void closeAll() { WATCHES.clear(); PREPARE.clear(); for (DhGroundObjectWorld w : WORLDS.values()) w.store.close(); WORLDS.clear(); }
    @SubscribeEvent public static void onCommands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("radar_dhobjects").requires(s -> s.hasPermission(2)).executes(c -> {
            String text = "[FarMesh objects] enabled=" + DhGroundConfig.meshObjects() + " radius=" + DhGroundConfig.meshObjectsRadius()
                    + " worlds=" + WORLDS.size() + " watchers=" + WATCHES.size() + " previews=" + previews + " packets=" + packets + " bytes<=" + bytes
                    + " prepare=" + PREPARE.inFlightCount() + "/" + PREPARE.activeCount() + "/" + PREPARE.pendingCount() + " lowflight=" + FlightWorkPressure.active()
                    + " pressure=" + PREPARE.pressureTicks
                    + " timeout=" + PREPARE.timedOut + PRODUCER.status() + " dhApi=" + DhGroundObjectDhAccess.status();
            c.getSource().sendSuccess(() -> Component.literal(text), false); return 1;
        }));
    }
}
