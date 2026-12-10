package com.yourname.radaraddon.dh;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.dhground.DhGroundObjectPrepareBackend;
import java.util.LinkedHashMap;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;

/** Native POIs share the proven bounded scheduler, but never import/build any FarMesh data. */
final class DhPoiPrepareBackend implements DhGroundObjectPrepareBackend<DhPoiWorld> {
    private static final TicketType<Long> TICKET = TicketType.create("radaraddon_dh_poi", Long::compare);
    private final DhPoiGenerationGate physical = new DhPoiGenerationGate();
    private final LinkedHashMap<Long, DhPoiChunkRequest> active = new LinkedHashMap<>();
    private final ThreadPoolExecutor dispatcher = new ThreadPoolExecutor(1, 1, 30, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(4), runnable -> {
                Thread thread = new Thread(runnable, "radaraddon-dh-poi-chunks"); thread.setDaemon(true); return thread;
            });
    private long warnedAt = Long.MIN_VALUE;
    long requests, failures;
    DhPoiPrepareBackend() { dispatcher.allowCoreThreadTimeOut(true); }
    @Override public boolean wanted(DhPoiWorld world, int x, int z) { return DhPoiServer.wanted(world, x, z); }
    @Override public boolean captured(DhPoiWorld world, int x, int z) {
        // The scheduler name is legacy. Here this means only that our finite submission
        // grace ended; it never claims native DH captured, saved or rendered a chunk.
        return world.updates.releasable(x, z, DhPoiServer.tick());
    }
    @Override public double millisPerTick(DhPoiWorld world) {
        return physical.count() >= DhConfig.poiConcurrency() ? Double.POSITIVE_INFINITY : world.level.getServer().getAverageTickTime();
    }
    @Override public CompletableFuture<Boolean> acquire(DhPoiWorld world, int x, int z, long ticket, boolean actualWorld) {
        DhPoiGenerationPermit permit = physical.acquire(DhConfig.poiConcurrency());
        if (permit == null) return CompletableFuture.completedFuture(false);
        DhPoiChunkRequest request = new DhPoiChunkRequest(world, x, z, ticket, permit);
        active.put(ticket, request);
        try {
            // Radius 0 requests FULL (level 33), without entity/block ticking tickets.
            world.level.getChunkSource().addRegionTicket(TICKET, new ChunkPos(x, z), 0, ticket);
            request.ticketAdded = true; requests++;
            dispatcher.execute(request);
        } catch (RuntimeException | LinkageError failure) {
            permit.release(); request.result.completeExceptionally(failure);
        } catch (Error fatal) { permit.release(); throw fatal; }
        return request.result;
    }
    @Override public void ready(DhPoiWorld world, int x, int z, long tick) {
        for (DhPoiChunkRequest request : active.values())
            if (request.world == world && request.x == x && request.z == z && !request.announced) {
                request.announced = true; world.updates.changed(x, z, tick); break;
            }
    }
    @Override public void release(DhPoiWorld world, int x, int z, long ticket) {
        DhPoiChunkRequest request = active.remove(ticket);
        if (request == null) return;
        request.alive = false;
        // A queued request can release now; a physically issued MC future retains its
        // permit until completion. Never cancel Minecraft's underlying shared future.
        if (dispatcher.remove(request)) request.permit.release();
        request.result.cancel(false);
        if (request.ticketAdded) world.level.getChunkSource().removeRegionTicket(TICKET, new ChunkPos(x, z), 0, ticket);
    }
    @Override public void failure(DhPoiWorld world, int x, int z, Throwable failure) {
        failures++;
        long now = System.nanoTime();
        if (warnedAt == Long.MIN_VALUE || now - warnedAt > 10_000_000_000L) {
            warnedAt = now; RadarAddonMod.LOGGER.warn("DH POI FULL preparation unavailable at " + x + "," + z, failure);
        }
    }
    int physicalCount() { return physical.count(); }
    void stopped() { physical.stopped(); }
}
