package com.yourname.radaraddon.dhground;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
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

/** Bounded observed-geometry service. No pre-generation, tickets, getChunk or client-specified coordinates. */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class DhGroundObjectServer {
    private static final int MAX_WORLDS = 8, MAX_WATCHERS = 64, LOOKUPS = 64;
    private static final int BYTES_PER_TICK = 128 * 1024, BYTES_PER_PLAYER_TICK = 64 * 1024;
    private static final long CAPTURE_NANOS = 500_000L, SERVICE_NANOS = 1_000_000L;
    private static final Map<ServerLevel, DhGroundObjectWorld> WORLDS = new IdentityHashMap<>();
    private static final Map<ServerPlayer, DhGroundObjectWatch> WATCHES = new LinkedHashMap<>();
    private static final AtomicLong EPOCH = new AtomicLong(System.nanoTime() & Long.MAX_VALUE);
    private static long tick, packets, bytes;
    private static int scanCursor, sendCursor, worldCursor;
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
            long stamp = (((level.getSeed() * 31 + dimension.hashCode()) * 31 + level.getMinBuildHeight()) * 31 + level.getHeight()) * 31 + 1;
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
            if (tick - w.lastWanted > 1200) { w.store.close(); i.remove(); }
        }
        if (WATCHES.isEmpty()) return;
        long started = System.nanoTime(), deadline = started + SERVICE_NANOS;
        List<DhGroundObjectWatch> watches = new ArrayList<>(WATCHES.values());
        LinkedHashSet<DhGroundObjectWorld> wantedWorlds = new LinkedHashSet<>();
        for (DhGroundObjectWatch w : watches) wantedWorlds.add(w.world);
        List<DhGroundObjectWorld> worlds = new ArrayList<>(wantedWorlds);
        // One selected world, one deadline, at most one same-tick copy attempt across the entire server.
        DhGroundObjectWorld selected = worlds.get(Math.floorMod(worldCursor++, worlds.size()));
        selected.store.tick(selected.level, tick, started + CAPTURE_NANOS);
        for (DhGroundObjectChunk chunk : selected.store.drain(4))
            for (DhGroundObjectWatch w : watches) if (w.world == selected) w.offer(chunk);

        int allowance = BYTES_PER_TICK;
        // Round-robin peers; multiple small records may fit, but a dense 33 KiB chunk is never starved by a smaller cap.
        for (int n = 0; n < watches.size() * 4 && allowance > 512 && System.nanoTime() < deadline; n++) {
            DhGroundObjectWatch w = watches.get(Math.floorMod(sendCursor++, watches.size()));
            DhGroundObjectChunk chunk = w.take(Math.min(allowance, BYTES_PER_PLAYER_TICK - w.sentThisTick));
            if (chunk == null || !w.within(chunk.chunkX, chunk.chunkZ)) continue;
            send(w, chunk);
            int size = DhGroundObjectWatch.wireBytes(chunk); allowance -= size; bytes += size; packets++;
            w.delivered(chunk);
        }
        // Sending precedes discovery, so a slow scan cannot indefinitely starve already prepared updates.
        for (int n = 0; n < LOOKUPS && System.nanoTime() < deadline; n++) {
            DhGroundObjectWatch w = watches.get(Math.floorMod(scanCursor++, watches.size()));
            long key = w.next(); int cx = DhGroundObjectChunk.x(key), cz = DhGroundObjectChunk.z(key);
            if (!w.within(cx, cz)) continue;
            DhGroundObjectChunk available = w.world.store.get(cx, cz);
            if (available != null) w.offer(available);
            w.world.store.request(cx, cz, tick);
        }
    }

    private static void send(DhGroundObjectWatch w, DhGroundObjectChunk chunk) {
        DhGroundNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> w.player),
                new DhGroundObjectPacket(w.world.level.dimension().location().toString(), w.world.epoch, w.subscription, chunk));
    }

    private static void dirty(Object access, int cx, int cz) {
        if (!(access instanceof ServerLevel level) || !VS2ReflectionHelper.isLiveMinecraftLevel(level)
                || !level.getServer().isSameThread()) return;
        DhGroundObjectWorld w = WORLDS.get(level);
        if (w != null) for (DhGroundObjectWatch watch : WATCHES.values())
            if (watch.world == w && watch.within(cx, cz)) { w.store.dirty(cx, cz); break; }
    }
    @SubscribeEvent public static void onPlace(BlockEvent.EntityPlaceEvent e) { dirty(e.getLevel(), e.getPos().getX() >> 4, e.getPos().getZ() >> 4); }
    @SubscribeEvent public static void onBreak(BlockEvent.BreakEvent e) { dirty(e.getLevel(), e.getPos().getX() >> 4, e.getPos().getZ() >> 4); }
    @SubscribeEvent public static void onFluid(BlockEvent.FluidPlaceBlockEvent e) { dirty(e.getLevel(), e.getPos().getX() >> 4, e.getPos().getZ() >> 4); }
    @SubscribeEvent public static void onLoad(ChunkEvent.Load e) { dirty(e.getLevel(), e.getChunk().getPos().x, e.getChunk().getPos().z); }
    @SubscribeEvent public static void onLogout(PlayerEvent.PlayerLoggedOutEvent e) { if (e.getEntity() instanceof ServerPlayer player) WATCHES.remove(player); }
    @SubscribeEvent public static void onLevelUnload(LevelEvent.Unload e) {
        if (!(e.getLevel() instanceof ServerLevel level) || !VS2ReflectionHelper.isLiveMinecraftLevel(level)
                || !level.getServer().isSameThread()) return;
        DhGroundObjectWorld w = WORLDS.remove(level);
        if (w != null) { WATCHES.values().removeIf(watch -> watch.world == w); w.store.close(); }
    }
    @SubscribeEvent public static void onStopped(ServerStoppedEvent e) { closeAll(); tick = packets = bytes = 0; }
    private static void closeAll() { WATCHES.clear(); for (DhGroundObjectWorld w : WORLDS.values()) w.store.close(); WORLDS.clear(); }
    @SubscribeEvent public static void onCommands(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("radar_dhobjects").requires(s -> s.hasPermission(2)).executes(c -> {
            String text = "[FarMesh objects] enabled=" + DhGroundConfig.meshObjects() + " radius=" + DhGroundConfig.meshObjectsRadius()
                    + " worlds=" + WORLDS.size() + " watchers=" + WATCHES.size() + " packets=" + packets + " bytes<=" + bytes;
            c.getSource().sendSuccess(() -> Component.literal(text), false); return 1;
        }));
    }
}
