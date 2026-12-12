package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.dhground.DhGroundObjectPrepareBackend;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;

/** Count physical FULL requests even after withdrawal, until Minecraft actually completes them. */
final class CampaignConstructionBackend implements DhGroundObjectPrepareBackend<ServerLevel> {
    private static final TicketType<Long> TICKET = TicketType.create("radaraddon_construction", Long::compare);
    private final Map<Long, CampaignConstructionRequest> requests = new HashMap<>();
    private final java.util.Set<CampaignConstructionRequest> physical = new java.util.HashSet<>();
    private int limit = 1;
    synchronized void limit(int value) { limit = Math.max(1, Math.min(4, value)); }
    private synchronized boolean full() { return physical.size() >= limit; }
    private final ThreadPoolExecutor dispatcher = new ThreadPoolExecutor(1, 1, 30, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(4), task -> {
                Thread thread = new Thread(task, "radaraddon-construction-chunks"); thread.setDaemon(true); return thread;
            });
    CampaignConstructionBackend() { dispatcher.allowCoreThreadTimeOut(true); }
    synchronized void finished(CampaignConstructionRequest request) { physical.remove(request); }
    synchronized int physicalCount() { return physical.size(); }
    synchronized void stopped() { physical.clear(); limit = 1; }
    @Override public boolean wanted(ServerLevel level, int x, int z) { return CampaignConstruction.wanted(level, x, z); }
    @Override public boolean captured(ServerLevel level, int x, int z) { return true; }
    @Override public double millisPerTick(ServerLevel level) {
        return full() ? Double.POSITIVE_INFINITY : level.getServer().getAverageTickTime();
    }
    @Override public CompletableFuture<Boolean> acquire(ServerLevel level, int x, int z, long ticket, boolean actualWorld) {
        CampaignConstructionRequest request = new CampaignConstructionRequest(this, level, x, z);
        synchronized (this) {
            if (full()) return CompletableFuture.completedFuture(false);
            physical.add(request);
        }
        requests.put(ticket, request);
        try {
            // FULL at level 33: no block/entity ticking and no client chunk transmission requested here.
            level.getChunkSource().addRegionTicket(TICKET, new ChunkPos(x, z), 0, ticket);
            request.ticketAdded = true;
            dispatcher.execute(request);
        } catch (RuntimeException | LinkageError error) { finished(request); request.result.completeExceptionally(error); }
        catch (Error fatal) { finished(request); throw fatal; }
        return request.result;
    }
    @Override public void ready(ServerLevel level, int x, int z, long tick) {}
    @Override public void release(ServerLevel level, int x, int z, long ticket) {
        CampaignConstructionRequest request = requests.remove(ticket);
        if (request == null) return;
        request.alive = false;
        if (dispatcher.remove(request)) finished(request);
        request.result.cancel(false);
        if (request.ticketAdded) level.getChunkSource().removeRegionTicket(TICKET, new ChunkPos(x, z), 0, ticket);
    }
    @Override public void failure(ServerLevel level, int x, int z, Throwable error) {
        RadarAddonMod.LOGGER.warn("Construction FULL preparation failed at {},{}", x, z, error);
    }
}
