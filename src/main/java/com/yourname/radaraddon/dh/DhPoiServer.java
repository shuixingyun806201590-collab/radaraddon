package com.yourname.radaraddon.dh;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.dhground.DhGroundObjectPrepareQueue;
import com.yourname.radaraddon.world.FlightVisualBudget;
import com.yourname.radaraddon.world.FlightWorkPressure;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Native DH preparation and publication. Every FULL request must originate from
 * a campaign lease inside a live server-validated native viewer footprint.
 * Already resident road chunks may also be published without a preparation request.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class DhPoiServer {
    private static final int MAX_WORLDS = 8, MAX_WATCHERS = 64;
    private static final long SERVICE_NANOS = 1_000_000L;
    private static final Map<ServerLevel, DhPoiWorld> WORLDS = new IdentityHashMap<>();
    private static final Map<ServerPlayer, DhPoiWatch> WATCHES = new LinkedHashMap<>();
    private static final DhPoiPrepareBackend PRODUCER = new DhPoiPrepareBackend();
    private static final DhGroundObjectPrepareQueue<DhPoiWorld> PREPARE = new DhGroundObjectPrepareQueue<>(PRODUCER);
    private static DhPoiDhAccess access;
    private static long ticks;
    private static int worldCursor;
    private DhPoiServer() {}

    private static boolean owned(ServerLevel level) {
        // The FakeLevel test MUST precede chunk/server/VS access.
        return VS2ReflectionHelper.isLiveMinecraftLevel(level) && level.getServer().isSameThread();
    }
    private static boolean apiReady(ServerLevel level) {
        // A quick server restart can observe the normally closed adapter before its
        // worker terminates. Recheck the provider on later ticks instead of caching
        // that closed instance forever. Poisoned workers remain quarantined there.
        if (access == null || access.isClosed()) access = DhPoiDhAccess.optional().orElse(null);
        return access != null && access.ready(level);
    }
    static long tick() { return ticks; }

    public static void demand(ServerPlayer player, boolean enabled, int radius, boolean roadsOnly) {
        if (player == null || !(player.level() instanceof ServerLevel level) || !owned(level)) return;
        if (!enabled || !DhConfig.poi()) { WATCHES.remove(player); return; }
        if (radius < 512 || radius > 16384) return;
        DhPoiWatch old = WATCHES.get(player);
        if (old != null && old.world.level != level) { WATCHES.remove(player); old = null; }
        if (old == null && WATCHES.size() >= MAX_WATCHERS) return;
        DhPoiWorld world = WORLDS.get(level);
        if (world == null) {
            if (WORLDS.size() >= MAX_WORLDS) return;
            world = new DhPoiWorld(level); WORLDS.put(level, world);
        }
        int acceptedRadius = Math.min(radius, DhConfig.poiRadius());
        if (old == null) {
            old = new DhPoiWatch(player, world, acceptedRadius, ticks);
            WATCHES.put(player,old);
        } else old.renew(acceptedRadius, ticks);
        old.roadsOnly = roadsOnly;
        // Discovery is asynchronous and starts even before available() first returns true.
        apiReady(level);
    }

    private static boolean position(DhPoiWatch watch) {
        ServerPlayer player = watch.player;
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(watch.world.level) || player.isRemoved()
                || player.connection == null || player.level() != watch.world.level || ticks > watch.expires) return false;
        if (watch.positionAt == ticks) return true;
        double x = player.getX(), z = player.getZ();
        Vec3 ship = VsPhysics.worldPos(VsPhysics.entityShip(player));
        if (ship != null) { x = ship.x; z = ship.z; }
        if (!Double.isFinite(x) || !Double.isFinite(z) || Math.abs(x) > 29_999_984 || Math.abs(z) > 29_999_984
                || !watch.world.level.getWorldBorder().isWithinBounds(x, z)
                || !validChunk(watch.world.level, (int) Math.floor(x / 16), (int) Math.floor(z / 16))) return false;
        watch.x = x; watch.z = z; watch.positionAt = ticks;
        watch.radius = Math.min(watch.radius, DhConfig.poiRadius());
        return true;
    }

    /** Capability of this world plus at least one native viewer, not a global legacy-disable flag. */
    public static boolean available(ServerLevel level) { return available(level,false); }

    private static boolean available(ServerLevel level, boolean roads) {
        if (!owned(level) || !DhConfig.poi()) return false;
        DhPoiWorld world = WORLDS.get(level);
        if (world == null) return false;
        for (DhPoiWatch watch : WATCHES.values())
            if (watch.world == world && (roads || !watch.roadsOnly) && position(watch)) return apiReady(level);
        return false;
    }

    /** A whole building footprint must fit inside one viewer, including server border checks. */
    public static boolean observes(ServerLevel level, double x, double z, double extent) {
        if (!owned(level) || !Double.isFinite(x) || !Double.isFinite(z) || !Double.isFinite(extent)
                || extent < 0 || extent > DhConfig.poiRadius() || Math.abs(x) + extent > 29_999_984
                || Math.abs(z) + extent > 29_999_984 || !available(level)) return false;
        // ChunkPos bounds only test intersection with the border. Validate the real
        // footprint coordinates too, including partially intersecting edge chunks.
        if (!level.getWorldBorder().isWithinBounds(x - extent, z - extent)
                || !level.getWorldBorder().isWithinBounds(x + extent, z + extent)) return false;
        int minX = (int) Math.floor((x - extent) / 16), maxX = (int) Math.floor((x + extent) / 16);
        int minZ = (int) Math.floor((z - extent) / 16), maxZ = (int) Math.floor((z + extent) / 16);
        if (!validChunk(level, minX, minZ) || !validChunk(level, minX, maxZ)
                || !validChunk(level, maxX, minZ) || !validChunk(level, maxX, maxZ)) return false;
        DhPoiWorld world = WORLDS.get(level);
        for (DhPoiWatch watch : WATCHES.values())
            if (watch.world == world && !watch.roadsOnly && position(watch) && watch.contains(x, z, extent)) return true;
        return false;
    }

    public static boolean hasBudget(ServerLevel level) {
        if (!available(level,true)) return false;
        double mspt = level.getServer().getAverageTickTime();
        return Double.isFinite(mspt) && mspt <= DhConfig.poiMaxMspt();
    }
    private static boolean validChunk(ServerLevel level, int x, int z) {
        return Math.abs((long) x) < 1_875_000 && Math.abs((long) z) < 1_875_000
                && level.getWorldBorder().isWithinBounds(new ChunkPos(x, z))
                && !VS2ReflectionHelper.isShipyardClaimChunk(level, x, z);
    }
    static boolean wanted(DhPoiWorld world, int x, int z) {
        return wanted(world,x,z,world != null && (world.roads.owns(x,z) || world.updates.submittedRoad(x,z)));
    }
    private static boolean wanted(DhPoiWorld world, int x, int z, boolean roads) {
        if (world == null || !owned(world.level) || WORLDS.get(world.level) != world || !DhConfig.poi()
                || !validChunk(world.level, x, z) || !apiReady(world.level)) return false;
        for (DhPoiWatch watch : WATCHES.values())
            if (watch.world == world && (roads || !watch.roadsOnly) && position(watch) && watch.contains(x * 16.0 + 8, z * 16.0 + 8, 11.314)) return true;
        return false;
    }
    private static double priority(DhPoiWorld world, int x, int z) {
        double best = Double.MAX_VALUE;
        for (DhPoiWatch watch : WATCHES.values()) if (watch.world == world && position(watch)) {
            double dx = x * 16.0 + 8 - watch.x, dz = z * 16.0 + 8 - watch.z;
            best = Math.min(best, dx * dx + dz * dz);
        }
        return best;
    }

    static boolean roadLease(DhPoiWorld world, int x, int z, UUID owner, boolean renew) {
        if (!renew) {
            PREPARE.releaseOwner(world,x,z,owner);
            return false;
        }
        return PREPARE.offer(world,x,z,Double.MAX_VALUE,ticks,owner)
                && PREPARE.holdsReady(world,x,z,owner,ticks)
                && world.level.getChunkSource().getChunkNow(x,z) != null;
    }

    /** Renew every working tick; true requires our real FULL lease, not only a loaded chunk. */
    public static boolean prepareChunk(ServerLevel level, int x, int z, UUID owner) {
        if (owner == null || !owned(level)) return false;
        DhPoiWorld world = WORLDS.get(level);
        if (!wanted(world, x, z, false)) return false;
        return PREPARE.offer(world, x, z, priority(world, x, z), ticks, owner)
                && PREPARE.holdsReady(world, x, z, owner, ticks)
                && level.getChunkSource().getChunkNow(x, z) != null;
    }
    public static void releasePrepared(ServerLevel level, int x, int z, UUID owner) {
        if (owner == null || !owned(level)) return;
        DhPoiWorld world = WORLDS.get(level);
        if (world != null) PREPARE.releaseOwner(world, x, z, owner);
    }
    /** Construction, final shapes, repair and undo converge here. Calls coalesce per chunk. */
    public static void changed(ServerLevel level, int x, int z) {
        if (!owned(level)) return;
        DhPoiWorld world = WORLDS.get(level);
        if (wanted(world, x, z)) world.updates.changed(x, z, ticks);
    }

    /**
     * A vanilla road chunk already exists. Legacy FarMesh clients do not
     * advertise a native POI lease. Permit only publishing this real chunk,
     * never preparing it or enabling construction outside an observer's area.
     * False means the bounded submission queue is full and the caller can retry.
     */
    public static boolean loadedRoad(ServerLevel level, int x, int z, boolean edited) {
        if (!owned(level) || !DhConfig.poi() || !validChunk(level, x, z)
                || level.getChunkSource().getChunkNow(x,z) == null) return true;
        apiReady(level); // nonblocking discovery, also safe when DH is absent
        if (access == null) return true;
        DhPoiWorld world = WORLDS.get(level);
        if (world == null) {
            if (WORLDS.size() >= MAX_WORLDS) return false;
            WORLDS.put(level, world = new DhPoiWorld(level));
        }
        return world.updates.road(x, z, ticks, edited);
    }

    public static void roadUnloaded(ServerLevel level, int x, int z) {
        if (!owned(level)) return;
        DhPoiWorld world = WORLDS.get(level);
        if (world != null) world.updates.roadUnloaded(x,z);
    }

    @SubscribeEvent public static void onTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        ticks++;
        if (!DhConfig.poi()) { closeAll(); return; }
        WATCHES.values().removeIf(watch -> !position(watch));
        for (Iterator<DhPoiWorld> it = WORLDS.values().iterator(); it.hasNext();) {
            DhPoiWorld world = it.next();
            boolean watched = false;
            for (DhPoiWatch watch : WATCHES.values()) if (watch.world == world) { watched = true; break; }
            if (!watched && !world.updates.hasRoads()) { close(world); it.remove(); }
        }
        // Cleanup is unconditional under pressure, even with zero viewers.
        // Native-DH POI FULL requests are optional background visual/world-building
        // preparation, not the player's physical terrain or a combat ticket. When
        // a real flight-seat rider is moving low, let already-running requests finish,
        // but start fewer *new* requests while the server is busy.
        boolean lowFlight = FlightWorkPressure.active() || FlightWorkPressure.backgroundLevel() != 0;
        if (lowFlight) for (DhPoiWorld world : WORLDS.values()) world.roads.stop(world);
        PREPARE.tick(ticks,
                FlightVisualBudget.concurrency(DhConfig.poiConcurrency(), lowFlight),
                FlightVisualBudget.maxMspt(DhConfig.poiMaxMspt(), lowFlight, ticks, 0));
        if (WORLDS.isEmpty() || access == null) return;
        long deadline = System.nanoTime() + SERVICE_NANOS;
        ArrayList<DhPoiWorld> worlds = new ArrayList<>(WORLDS.values());
        boolean submitted = false;
        for (int i = 0; i < worlds.size(); i++) {
            DhPoiWorld world = worlds.get(Math.floorMod(worldCursor + i, worlds.size()));
            world.updates.poll(access, ticks);
            if (world.level.dimension() == net.minecraft.world.level.Level.OVERWORLD) {
                boolean idle = !lowFlight && PREPARE.pendingCount()==0 && PREPARE.activeCount()<3
                        && world.updates.size()<64 && System.nanoTime()<deadline;
                world.roads.tick(world, WATCHES.values(), ticks, idle);
            }
            if (submitted || System.nanoTime() >= deadline) continue;
            if (!hasBudget(world.level) && !(world.updates.hasRoads() && owned(world.level)
                    && world.level.getServer().getAverageTickTime() <= DhConfig.poiMaxMspt()
                    && apiReady(world.level))) continue;
            // At most four loaded-only probes and one foreign API submission per tick.
            for (int probe = 0; probe < 4 && System.nanoTime() < deadline; probe++) {
                DhPoiUpdate edit = world.updates.next(ticks);
                if (edit == null) break;
                int x = DhPoiUpdates.x(edit.key), z = DhPoiUpdates.z(edit.key);
                LevelChunk chunk = world.level.getChunkSource().getChunkNow(x, z);
                if (world.roads.preparing(x,z) || chunk == null || !chunk.isLightCorrect()
                        || !(edit.loadedRoad ? validChunk(world.level, x, z) : wanted(world, x, z))) {
                    world.updates.later(edit, ticks); continue;
                }
                world.updates.submitted(edit, access.publish(world.level, chunk));
                submitted = true; break;
            }
        }
        worldCursor++;
    }

    private static void close(DhPoiWorld world) {
        world.roads.close(world);
        PREPARE.closeWorld(world); world.updates.clear();
        if (access != null) access.cancelLevel(world.level);
    }
    private static void closeAll() {
        WATCHES.clear(); PREPARE.clear();
        for (DhPoiWorld world : WORLDS.values()) close(world);
        WORLDS.clear();
    }
    @SubscribeEvent public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) WATCHES.remove(player);
    }
    @SubscribeEvent public static void onUnload(LevelEvent.Unload event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !owned(level)) return;
        DhPoiWorld world = WORLDS.remove(level);
        if (world != null) { WATCHES.values().removeIf(watch -> watch.world == world); close(world); }
    }
    @SubscribeEvent public static void onStopped(ServerStoppedEvent event) {
        closeAll(); PRODUCER.stopped(); ticks = 0; worldCursor = 0;
        if (access != null) access.close();
        access = null;
    }
    @SubscribeEvent public static void onCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("radar_dhpoi").requires(source -> source.hasPermission(2)).executes(context -> {
            long dirty = 0, submitted = 0, failed = 0, dropped = 0;
            for (DhPoiWorld world : WORLDS.values()) {
                dirty += world.updates.size(); submitted += world.updates.submittedUnconfirmed;
                failed += world.updates.failed; dropped += world.updates.dropped;
            }
            String status = "[DH POI] enabled=" + DhConfig.poi() + " cap=" + DhConfig.poiRadius()
                    + " worlds=" + WORLDS.size() + " viewers=" + WATCHES.size()
                    + " prepare=" + PREPARE.inFlightCount() + "/" + PREPARE.activeCount() + "/" + PREPARE.pendingCount()
                    + " roads=" + WORLDS.values().stream().map(w -> w.roads.status()).toList()
                    + " physical=" + PRODUCER.physicalCount() + " lowflight=" + FlightWorkPressure.active()
                    + " pressure=" + PREPARE.pressureTicks
                    + " timeout=" + PREPARE.timedOut + " dirty=" + dirty
                    + " submitted_unconfirmed=" + submitted + " failed=" + failed + " dropped=" + dropped
                    + " api=" + (access == null ? "not-discovered" : access.detail());
            context.getSource().sendSuccess(() -> Component.literal(status), false); return 1;
        }));
    }
}
