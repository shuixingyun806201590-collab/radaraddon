package com.yourname.radaraddon.campaign;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;

/** One resumable near-site preflight, or one pending journal cell. No tickets survive a world or site change. */
final class VillageContinuation {
    private VillageContinuation() {}
    private static final UUID OWNER = UUID.randomUUID();
    private static ServerLevel world;
    private static CampaignVillageFarJob job;
    private static CampaignVillageSite waiting;
    private static int cursor;
    private static long since, retry;
    private static long writes, batches, deferred;
    private static final int MULTIPLIER = 20;

    private static boolean near(ServerLevel l, CampaignNode n, CampaignVillageSite site) {
        return n != null && n.placed && !n.disabled && !n.placing
                && BlockPos.containing(n.pos).asLong() == site.anchor && CampaignBases.nearFlat(l, n.pos) <= 320;
    }

    static void maintain(ServerLevel l, CampaignSavedData d) {
        if (world != l) { clear(world); world = l; }
        if (job != null) {
            CampaignNode n = d.nodes.get(job.node);
            if (!job.valid(n) || !near(l,n,job.site)) { job.close(); job = null; }
            else if (!CampaignConstruction.spareConstruction(l)) job.access.release();
        }
        if (waiting == null) return;
        boolean timedOut = d.clock - since >= 100;
        if (timedOut || cursor != waiting.cursor || waiting.compacted || cursor >= waiting.writes.size()
                || !near(l,d.nodes.get(waiting.node),waiting) || !CampaignConstruction.spareConstruction(l)) {
            if (timedOut) retry = d.clock + 20;
            release();
        }
    }

    static void request(ServerLevel l, CampaignSavedData d, CampaignVillageSite site) {
        if (job != null || d.clock < retry || waiting != null && waiting != site
                || !CampaignBudget.room() || !CampaignConstruction.spareConstruction(l)) return;
        var pos = site.writes.get(site.cursor).pos();
        int x = pos.getX() >> 4, z = pos.getZ() >> 4;
        if (!CampaignConstruction.enabled(l) || !CampaignConstruction.valid(l,x,z)) return;
        if (waiting == null) { waiting = site; cursor = site.cursor; since = d.clock; deferred++; }
        CampaignConstruction.prepare(l,OWNER,ChunkPos.asLong(x,z));
    }

    static boolean start(ServerLevel l, CampaignSavedData d, CampaignVillageData data,
                         CampaignNode n, CampaignVillageSite site) {
        if (job != null || waiting != null || !CampaignConstruction.enabled(l)
                || !CampaignConstruction.spareConstruction(l) || !CampaignBudget.room()
                || !CampaignRoadQuery.planningReady(l)) return false;
        job = new CampaignVillageFarJob(l,d,data,n,site);
        job.access.residentFirst = true;
        tick(l,d,data);
        return true;
    }

    static boolean tick(ServerLevel l, CampaignSavedData d, CampaignVillageData data) {
        if (waiting != null && CampaignVillages.state(l, waiting.writes.get(cursor).pos()) != null) {
            CampaignVillageFarWork.pause(l);
            if (CampaignBudget.take()) place(l,d,d.nodes.get(waiting.node),data,waiting,3_000_000L);
            return true;
        }
        if (job == null) return false;
        CampaignVillageFarWork.pause(l);
        if (!CampaignBudget.take()) return true;
        boolean spare = CampaignConstruction.spareConstruction(l);
        long slice = Math.min(CampaignBudget.remaining(), spare ? 1_500_000L : CampaignVillageFarJob.SLICE_NANOS);
        boolean progress = slice > 0 && job.tick(d,data,d.nodes.get(job.node),
                CampaignVillageFarJob.SLICE_STEPS * (spare ? MULTIPLIER : 1),slice);
        if (job.done()) job = null;
        return progress || !CampaignBudget.room();
    }

    static boolean planning() { return job != null; }

    static void place(ServerLevel l, CampaignSavedData d, CampaignNode n, CampaignVillageData data,
                      CampaignVillageSite site, long nanos) {
        int before = site.cursor;
        int factor = CampaignConstruction.spareConstruction(l) ? MULTIPLIER : 1;
        long slice = Math.min(CampaignBudget.remaining(),nanos);
        // take() grants the first heavy operation even on a crowded tick. It can advance a single cell.
        CampaignVillages.place(l,d,n,data,site,slice,CampaignVillages.BLOCKS_PER_TICK * factor);
        writes += site.cursor - before;
        batches++;
        if (waiting == site && before != site.cursor) release();
    }

    static String status(ServerLevel l) {
        if (world != l) return "据点尚未调度";
        return "据点与沿路聚落 本次已核对 " + writes + " 格 / " + batches + " 批，待区块 " + deferred + " 次"
                + (job != null ? "，预检据点 " + job.node : waiting == null ? "" : "，等候据点 " + waiting.node);
    }

    private static void release() {
        if (waiting != null) CampaignConstruction.release(world, OWNER);
        waiting = null;
    }

    static void clear(ServerLevel l) {
        if (world != l) return;
        if (job != null) { job.close(); job = null; }
        release();
        world = null; writes = batches = deferred = retry = 0;
    }
}
