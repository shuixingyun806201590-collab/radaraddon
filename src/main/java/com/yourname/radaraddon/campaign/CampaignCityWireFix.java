package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.city.CityTramLink;
import net.minecraft.core.Direction;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Retire old tram chains using the original plan samples and the town's placement journal.
 * Only the server tick touches the world. Keep just unloaded links between visits, never a full plan.
 */
final class CampaignCityWireFix {
    private CampaignCityWireFix() {}

    /** Links looked at a tick; the pause after a round over every town (ticks). */
    static final int PER_TICK = 128;
    static final long PAUSE = 100;

    private static final boolean[] CLEAN = new boolean[CampaignCityData.SLOTS];
    private static int slot = -1, at, takenHere;
    private static final Map<Integer, List<CityTramLink>> deferred = new HashMap<>();
    private static List<CityTramLink> links, waiting;
    private static CampaignRoadJournal journal;
    static boolean usesJournal(CampaignRoadJournal candidate) { return journal == candidate; }
    private static CompletableFuture<List<CityTramLink>> finding;
    private static CompletableFuture<CampaignRoadJournal> loading;
    private static long resumeAt;
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();

    static void tick(ServerLevel l, CampaignCityData cd, long now) {
        if (now < resumeAt) return;
        if (links == null) { start(l, cd, now); return; }
        if (cd.state[slot] != CampaignCityData.BUILT || CampaignCityBuild.undoing(slot)) { links = null; journal = null; return; }
        CampaignRoadJournal j = journal;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        long deadline = System.nanoTime() + 1_000_000L;
        int looked = 0;
        while (at < links.size() && looked++ < PER_TICK) {
            if (looked > 1 && System.nanoTime() >= deadline) break;
            CityTramLink w = links.get(at++);
            p.set(w.x(), w.y(), w.z());
            long k = p.asLong();
            if (!j.placed.containsKey(k)) continue;                          // not the town's (never placed: a player's since)
            BlockState mine = Block.stateById(j.placed.get(k));
            if (!mine.is(Blocks.CHAIN) || mine.getValue(BlockStateProperties.WATERLOGGED)
                    || mine.getValue(BlockStateProperties.AXIS) != (w.alongX() ? Direction.Axis.X : Direction.Axis.Z)) continue;
            if (l.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null) { waiting.add(w); continue; }
            BlockState current = l.getBlockState(p);
            if (!current.isAir()) {
                if (current != mine) continue;
                if (!CampaignFarPreparation.setBlock(l, p, AIR, CampaignCityWork.FLAGS)) { waiting.add(w); continue; }
                takenHere++;
            }
            // Also retire an already broken link so automatic city repair cannot rebuild it.
            j.placed.put(k, Block.getId(AIR));
            j.dirty = true;
        }
        if (at < links.size()) return;
        if (takenHere > 0) RadarAddonMod.LOGGER.info("Campaign city {}: removed {} overhead tram links", slot, takenHere);
        CLEAN[slot] = waiting.isEmpty();
        if (!waiting.isEmpty()) deferred.put(slot, waiting);
        links = waiting = null;
        journal = null;
    }

    /** Read the saved plan and the placement journal on the planner pool. */
    private static void start(ServerLevel l, CampaignCityData cd, long now) {
        if (finding != null) {
            if (!finding.isDone()) return;
            List<CityTramLink> found;
            try { found = finding.join(); } catch (Exception ex) { found = null; RadarAddonMod.LOGGER.warn("Campaign city {}: its plan could not be made again for the tram wires: {}", slot, ex.toString()); }
            finding = null;
            if (found == null || found.isEmpty() || cd.state[slot] != CampaignCityData.BUILT || CampaignCityBuild.undoing(slot)) { CLEAN[slot] = true; return; }
            loadJournal(l, found);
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
            if (!CampaignCityRepair.near(l, cd, k) && l.getChunkSource().getChunkNow(cd.x[k] >> 4, cd.z[k] >> 4) == null) continue;
            slot = k;
            List<CityTramLink> retry = deferred.remove(k);
            if (retry != null) {
                loadJournal(l, retry);
                return;
            }
            CompletableFuture<com.yourname.radaraddon.campaign.city.CityPlan> plan = CampaignCityBuild.replan(cd, k);
            if (plan == null) { CLEAN[k] = true; continue; }                // no snapshot, or another planner's town
            finding = plan.thenApply(p -> p.legacyTramLinks);
            return;
        }
        slot = -1;
        resumeAt = now + PAUSE;
    }

    private static List<CityTramLink> pending;

    private static void loadJournal(ServerLevel l, List<CityTramLink> found) {
        CampaignRoadJournal mem = CampaignCityBuild.journalIfLoaded(slot);
        if (mem != null) { begin(found, mem); return; }
        int file = 100 + slot;
        loading = CompletableFuture.supplyAsync(() -> {
            CampaignRoadJournal f = new CampaignRoadJournal(file);
            f.read(f.file(l.getServer()), false, new CampaignJournalPacer());
            return f;
        }, CampaignCityBuild.pool());
        pending = found;
    }

    private static void begin(List<CityTramLink> found, CampaignRoadJournal j) {
        links = found;
        journal = j;
        at = 0;
        takenHere = 0;
        waiting = new ArrayList<>();
    }

    static void clear() {
        java.util.Arrays.fill(CLEAN, false);
        slot = -1; at = 0; takenHere = 0; waiting = null; deferred.clear(); links = null; journal = null; pending = null; resumeAt = 0;
        if (finding != null) finding.cancel(true);
        if (loading != null) loading.cancel(true);
        finding = null;
        loading = null;
    }
}
