package com.yourname.radaraddon.world;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * A short-lived hint to nonessential workers that a real player is flying
 * near ordinary world height on a moving VS flight seat. This never changes
 * chunk tickets, ship physics, weapons, entity ticking or render distance.
 *
 * Main server thread observes the existing rider motion state; workers read a
 * volatile expiry only. The world position comes from the existing VS seat
 * transform, never from a block/height query that could load a chunk.
 */
@Mod.EventBusSubscriber(modid = RadarAddonMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class FlightWorkPressure {
    private static final boolean ENABLED =
            !"false".equalsIgnoreCase(System.getProperty("radaraddon.lowFlightWorkPriority"));
    private static final long LINGER_NS = 1_500_000_000L;
    /** Broad world-height gate, not an invented exact above-ground measurement. */
    private static final double ABOVE_SEA_MAX = 512.0;
    private static volatile boolean observed, integratedHost;
    private static volatile long expiresAt;

    private static final FlightLoadWindow LOAD = new FlightLoadWindow();
    private static long tickStart, report;
    private static int structures, rays, sweeps, peak;
    private static long lastMapReport;
    private static int mapReads;

    private FlightWorkPressure() {}

    public static int level() { return ENABLED ? LOAD.read(System.nanoTime()) : 0; }

    // Optional producers share one signal, including physical RAM and commit
    // pressure from the local host. Never change flight physics or prediction
    // based on another player's memory. This only reads published fields.
    public static int backgroundLevel() {
        int signal = integratedHost && ENABLED
                ? Math.max(level(), com.yourname.radaraddon.dhground.DhGroundMemoryGuard.pressure()) : level();
        return Math.max(signal,BackgroundBudget.LIVE.band());
    }

    public static double predictionFraction() { return FlightLoadWindow.predictionFraction(level()); }

    public static void deferredStructure() { structures++; }
    public static void deferredSight() { rays++; }
    public static void deferredSweep() { sweeps++; }

    private static void sample(long now, boolean integrated) {
        integratedHost = integrated;
        Runtime vm = Runtime.getRuntime();
        int frames = integrated ? Math.max(FlightFramePressure.recent(now), TerrainPacing.integrated(now)) : 0;
        LOAD.finish(now, tickStart == 0 ? 0 : now - tickStart, frames, vm.totalMemory() - vm.freeMemory(), vm.maxMemory());
        var budget = BackgroundBudget.LIVE;
        int host = !integrated ? 0 : com.yourname.radaraddon.dhground.DhGroundMemoryGuard.emergency()
                ? 3 : com.yourname.radaraddon.dhground.DhGroundMemoryGuard.pressure();
        if (budget.sample(now,host,
                LOAD.read(now),vm.totalMemory()-vm.freeMemory(),vm.maxMemory()))
            RadarAddonMod.LOGGER.debug("[Budget86] band={} allocationMiBs={} sharedKiB={}",
                    budget.band(),budget.rateMiB(),budget.remainingKiB());
        peak = Math.max(peak, backgroundLevel());
        if (now < report) return;
        if ((structures | rays | sweeps | peak) != 0)
            RadarAddonMod.LOGGER.debug("[FlightWork82] peak={} locationDeferred={} sightDeferred={} sweepDeferred={}",
                    peak, structures, rays, sweeps);
        structures = rays = sweeps = peak = 0;
        report = now + 10_000_000_000L;
    }

    /** Optional WorldMap bridge. Only the extra region refresh can use the last saved snapshot. */
    public static boolean readSavedRegion(ServerLevel level) {
        var server = level.getServer();
        if (!server.isSameThread() || server.isDedicatedServer() || !server.isRunning()) return false;
        // active() is process-wide. A LAN guest in a different dimension
        // must not switch this level to an older on-disk view by themselves.
        boolean flying = false;
        for (ServerPlayer p : level.players()) {
            var seat = p.getVehicle();
            if (seat != null && (RiderChunkGate.tooFast(p) || active()
                    && RiderWorldHeight.isFlightSeat(seat) && RiderChunkGate.movingSeat(p, seat))) {
                flying = true;
                break;
            }
        }
        if (!flying) return false;
        mapReads++;
        long now = System.nanoTime();
        if (lastMapReport == 0 || now - lastMapReport >= 30_000_000_000L) {
            RadarAddonMod.LOGGER.debug("[MapFlight86] extra region saves avoided={}", mapReads);
            lastMapReport = now;
            mapReads = 0;
        }
        return true;
    }

    public static boolean active() {
        return ENABLED && observed && System.nanoTime() - expiresAt < 0L;
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (!ENABLED || event.getServer() == null || !event.getServer().isSameThread()) return;
        long now = System.nanoTime();
        if (event.phase == TickEvent.Phase.START) { tickStart = now; return; }
        sample(now, !event.getServer().isDedicatedServer());
        for (ServerPlayer player : event.getServer().getPlayerList().getPlayers()) {
            if (player.isSpectator() || !(player.level() instanceof ServerLevel level)) continue;
            Entity seat = player.getVehicle();
            if (!RiderWorldHeight.isFlightSeat(seat)) continue;
            if (!RiderChunkGate.movingSeat(player, seat) && !RiderChunkGate.tooFast(player)) continue;
            Vec3 at = VsPhysics.viewerPosition(player);
            if (at == null || !Double.isFinite(at.y) || at.y - level.getSeaLevel() > ABOVE_SEA_MAX) continue;
            expiresAt = System.nanoTime() + LINGER_NS;
            observed = true;
            break;
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        LOAD.reset();
        BackgroundBudget.LIVE.reset();
        lastMapReport = mapReads = 0;
        tickStart = report = 0;
        structures = rays = sweeps = peak = 0;
        observed = integratedHost = false;
        expiresAt = 0L;
    }
}
