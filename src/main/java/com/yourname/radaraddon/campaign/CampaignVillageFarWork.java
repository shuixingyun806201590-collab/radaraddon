package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.dh.DhPoiServer;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** One optional remote static compound at a time. Weapon placement and the node's placed/placing lifecycle stay with CampaignBases. */
final class CampaignVillageFarWork {
    static final double EXTENT = 384.0;
    private static ServerLevel level;
    private static CampaignVillageFarJob job;
    private static CampaignVillageAccess writing;
    private static CampaignVillageSite writingSite;
    private static int nextNode, writingCursor;
    private static long writingSince;
    private CampaignVillageFarWork() {}

    static void maintain(ServerLevel current, CampaignSavedData campaign) {
        if (level != null && level != current) clear(level);
        if (!campaign.enabled || campaign.paused || !DhPoiServer.available(current)) { clear(current); return; }
        if (job != null) {
            CampaignNode node = campaign.nodes.get(job.node);
            if (!job.valid(node) || !eligible(current, node)) { job.close(); job = null; }
        }
        if (writing != null) {
            CampaignNode node = campaign.nodes.get(writingSite.node);
            if (!eligible(current, node) || node == null || writingSite.anchor != BlockPos.containing(node.pos).asLong()
                    || writingSite.cursor >= writingSite.writes.size()) releaseWriting();
        }
        if (!DhPoiServer.hasBudget(current)) pause(current);
    }

    static void tick(ServerLevel current, CampaignSavedData campaign, CampaignVillageData data) {
        if (!DhPoiServer.available(current) || !DhPoiServer.hasBudget(current) || !CampaignBudget.room()) { pause(current); return; }
        // A first lazy road mask/centerline build is not bounded work. Let the normal road lifecycle prepare its caches.
        if (!CampaignRoadQuery.planningReady(current)) { pause(current); return; }
        level = current;
        if (job != null) {
            if (!CampaignBudget.take()) { pause(current); return; }
            job.tick(campaign, data, campaign.nodes.get(job.node));
            if (job.done()) { job.close(); job = null; nextNode++; }
            return;
        }
        if (data.sites.size() > 4096) { pause(current); return; } // bounded optional history scan; normal near journals still work
        List<CampaignNode> nodes = new ArrayList<>(campaign.nodes.values());
        if (nodes.isEmpty() || nodes.size() > 128) { clear(current); return; }
        for (int i = 0; i < nodes.size(); i++) {
            CampaignNode node = nodes.get(Math.floorMod(nextNode + i, nodes.size()));
            if (!eligible(current, node)) continue;
            CampaignVillageSite site = CampaignVillages.site(current, data, node);
            if (site == null || site.layoutRevision != 3) continue; // old revision-1/2 journals retain their original near path
            if (site.cursor < site.writes.size()) {
                if (campaign.clock < site.retry) continue;
                if (!CampaignBudget.take()) { pause(current); return; }
                if (writingSite != site) { releaseWriting(); writingSite = site; writing = new CampaignVillageAccess(current, campaign, data, UUID.randomUUID()); writingCursor = site.cursor; writingSince = campaign.clock; }
                var position = site.writes.get(site.cursor).pos();
                if (!writing.ready(position.getX(), position.getZ(), position.getX(), position.getZ())) {
                    if (campaign.clock - writingSince >= CampaignVillageFarJob.WAIT_TICKS) {
                        site.retry = campaign.clock + 100; data.setDirty(); releaseWriting(); nextNode++;
                    }
                    return;
                }
                VillageContinuation.place(current, campaign, node, data, site, CampaignVillageFarJob.SLICE_NANOS);
                if (site.cursor != writingCursor) { writingCursor = site.cursor; writingSince = campaign.clock; }
                if (site.cursor >= site.writes.size()) { releaseWriting(); nextNode++; }
                return;
            }
            int count = CampaignVillageClusters.plan(site.type, site.layoutSeed).pieces().size();
            if (site.slot >= count) {
                if (!site.compacted) { CampaignVillages.compact(site); data.setDirty(); }
                continue; // deferred external road links keep the original near connection path
            }
            if (campaign.clock < site.retry || !CampaignBudget.take()) continue;
            releaseWriting();
            job = new CampaignVillageFarJob(current, campaign, data, node, site);
            job.tick(campaign, data, node);
            if (job.done()) { job.close(); job = null; nextNode++; }
            return;
        }
        releaseWriting();
    }

    private static boolean eligible(ServerLevel level, CampaignNode node) {
        return node != null && !node.disabled && !node.placing && CampaignBases.nearFlat(level, node.pos) > 320
                && DhPoiServer.observes(level, node.pos.x, node.pos.z, EXTENT);
    }
    static void pause(ServerLevel current) {
        if (level != current) return;
        if (job != null) job.access.release();
        releaseWriting();
    }
    static void clear(ServerLevel current) {
        if (level != null && level != current) return;
        if (job != null) { job.close(); job = null; }
        releaseWriting(); level = null; nextNode = 0;
    }
    private static void releaseWriting() { if (writing != null) writing.release(); writing = null; writingSite = null; }
}
