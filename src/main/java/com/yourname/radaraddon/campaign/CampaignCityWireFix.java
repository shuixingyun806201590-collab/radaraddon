package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.city.CityTramWires;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChainBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * CITY-34 (user 11-12, the capital's square on the map: "电车的铁轨上放的电线莫名其妙在地标上悬空"): towns built before v40 have tram
 * span wires strung where no mast could stand (over the round square, across a junction). This takes them down where they hang: a
 * built town at a time, its plan made again from its snapshot as it was built (CampaignCityBuild.replan, the planner's pool) and its
 * loose spans found there (CityTramWires.loose, on the pool too), its journal read off the server thread (and kept as the town's
 * own, so the change is saved and undone with the town); then a slice of the links a tick: a chain the town placed, still as placed,
 * is cleared and its journal entry made air. Only loaded chunks (a link in an unloaded one waits for a later round); a block somebody
 * changed is not the town's any more. A town gone over with nothing left waiting is not looked at again this server run; one with no
 * snapshot or built by another planner is passed over. Server thread only.
 */
final class CampaignCityWireFix {
    private CampaignCityWireFix() {}

    /** Links looked at a tick; the pause after a round over every town (ticks). */
    static final int PER_TICK = 512;
    static final long PAUSE = 6000;

    private static final boolean[] CLEAN = new boolean[CampaignCityData.SLOTS];
    private static int slot = -1, at, takenHere, waiting, takenRound;
    private static List<int[]> links;
    private static CampaignRoadJournal journal;
    static boolean usesJournal(CampaignRoadJournal candidate) { return journal == candidate; }
    private static CompletableFuture<List<int[]>> finding;
    private static CompletableFuture<CampaignRoadJournal> loading;
    private static long resumeAt;
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();

    static void tick(ServerLevel l, CampaignCityData cd, long now) {
        if (now < resumeAt) return;
        if (links == null) { start(l, cd, now); return; }
        if (cd.state[slot] != CampaignCityData.BUILT || CampaignCityBuild.undoing(slot)) { links = null; journal = null; return; }
        CampaignRoadJournal j = journal;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int looked = 0;
        while (at < links.size() && looked++ < PER_TICK) {
            int[] w = links.get(at++);
            p.set(w[0], w[1], w[2]);
            long k = p.asLong();
            if (!j.placed.containsKey(k)) continue;                          // not the town's (never placed: a player's since)
            BlockState mine = Block.stateById(j.placed.get(k));
            if (!(mine.getBlock() instanceof ChainBlock)) continue;
            if (l.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null) { waiting++; continue; }
            if (l.getBlockState(p) != mine) continue;                      // someone's since
            if (!CampaignFarPreparation.setBlock(l, p, AIR, CampaignCityWork.FLAGS)) continue;
            j.placed.put(k, Block.getId(AIR));
            j.dirty = true;
            takenHere++;
        }
        if (at < links.size()) return;
        if (takenHere > 0) RadarAddonMod.LOGGER.info("Campaign city {}: {} links of tram span wires hanging on nothing taken down{}", slot, takenHere, waiting > 0 ? " (" + waiting + " wait for their chunks)" : "");
        takenRound += takenHere;
        CLEAN[slot] = waiting == 0;
        links = null;
        journal = null;
    }

    /** The next built town to go over: its loose spans found and its journal read off the server thread; after the last, a pause. */
    private static void start(ServerLevel l, CampaignCityData cd, long now) {
        if (finding != null) {
            if (!finding.isDone()) return;
            List<int[]> found;
            try { found = finding.join(); } catch (Exception ex) { found = null; RadarAddonMod.LOGGER.warn("Campaign city {}: its plan could not be made again for the tram wires: {}", slot, ex.toString()); }
            finding = null;
            if (found == null || found.isEmpty() || cd.state[slot] != CampaignCityData.BUILT || CampaignCityBuild.undoing(slot)) { CLEAN[slot] = true; return; }
            CampaignRoadJournal mem = CampaignCityBuild.journalIfLoaded(slot);
            if (mem != null) { begin(found, mem); return; }
            int file = 100 + slot;
            loading = CompletableFuture.supplyAsync(() -> { CampaignRoadJournal f = new CampaignRoadJournal(file); f.load(l); return f; }, CampaignCityBuild.pool());
            pending = found;
            return;
        }
        if (loading != null) {
            if (!loading.isDone()) return;
            CampaignRoadJournal got;
            try { got = loading.join(); } catch (Exception ex) { got = null; RadarAddonMod.LOGGER.warn("Campaign city {}: its journal could not be read for the tram wires: {}", slot, ex.toString()); }
            loading = null;
            if (got == null || cd.state[slot] != CampaignCityData.BUILT || CampaignCityBuild.undoing(slot)) { CLEAN[slot] = got == null; pending = null; return; }
            begin(pending, CampaignCityBuild.adopt(slot, got));
            pending = null;
            return;
        }
        for (int k = slot + 1; k < CampaignCityData.SLOTS; k++) {
            if (cd.state[k] != CampaignCityData.BUILT || CampaignCityBuild.undoing(k) || CLEAN[k]) continue;
            slot = k;
            CompletableFuture<com.yourname.radaraddon.campaign.city.CityPlan> plan = CampaignCityBuild.replan(cd, k);
            if (plan == null) { CLEAN[k] = true; continue; }                // no snapshot, or another planner's town
            finding = plan.thenApplyAsync(CityTramWires::loose, CampaignCityBuild.pool());
            return;
        }
        if (takenRound > 0) RadarAddonMod.LOGGER.info("Campaign cities: {} links of tram span wires hanging on nothing taken down this round", takenRound);
        takenRound = 0;
        slot = -1;
        resumeAt = now + PAUSE;
    }

    private static List<int[]> pending;

    private static void begin(List<int[]> found, CampaignRoadJournal j) {
        links = found;
        journal = j;
        at = 0;
        takenHere = 0;
        waiting = 0;
    }

    static void clear() {
        java.util.Arrays.fill(CLEAN, false);
        slot = -1; at = 0; takenHere = 0; waiting = 0; takenRound = 0; links = null; journal = null; pending = null; resumeAt = 0;
        if (finding != null) finding.cancel(true);
        if (loading != null) loading.cancel(true);
        finding = null;
        loading = null;
    }
}
