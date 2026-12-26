package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.city.CityRoofStairs;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;

import java.util.concurrent.CompletableFuture;

/**
 * User 11-08 ("有个房子的屋顶有问题 台阶建反了"): towns built before the templates were fixed have roofs whose stairs were laid back
 * to front (the 1941 barracks' and the town hall's hipped roofs, the Speicher turret's and the clock tower's copper caps). This turns
 * them round where they stand: a built town at a time, its journal read off the server thread (and kept as the town's own, so the
 * change is saved and undone with the town), a slice of its entries a tick; a bottom stair the town placed, still as placed, that
 * CityRoofStairs finds back to front among the town's own blocks round it is turned and its journal entry with it. Only loaded chunks
 * (a stair with a neighbour in an unloaded one waits for a later round); a block somebody changed is not the town's any more. A town
 * gone over with nothing turned and nothing waiting is not looked at again this server run. Server thread only.
 */
final class CampaignCityRoofFix {
    private CampaignCityRoofFix() {}

    /** Journal entries looked at a tick; the pause after a round over every town (ticks). */
    static final int PER_TICK = 4096;
    static final long PAUSE = 6000;

    private static final boolean[] CLEAN = new boolean[CampaignCityData.SLOTS];
    private static int slot = -1, fixedHere, waiting, fixedRound;
    private static CampaignRoadJournal.Column.Cursor entries;
    private static java.util.Iterator<Long> footprint;
    private static final int CHUNKS_PER_STEP = 32;
    private static CampaignRoadJournal journal;
    static boolean usesJournal(CampaignRoadJournal candidate) { return journal == candidate; }
    private static CompletableFuture<CampaignRoadJournal> loading;
    private static long resumeAt;
    /** Set by the lookup when a neighbour's chunk is not loaded (the stair waits). */
    private static final boolean[] UNLOADED = new boolean[1];

    static void tick(ServerLevel l, CampaignCityData cd, long now) {
        if (now < resumeAt) return;
        if (entries == null) { start(l, cd, now); return; }
        if (cd.state[slot] != CampaignCityData.BUILT || CampaignCityBuild.undoing(slot)
                || CampaignCityBuild.journalIfLoaded(slot) != journal) { entries = null; journal = null; return; }
        CampaignRoadJournal j = journal;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int looked = 0;
        while (looked++ < PER_TICK) {
            // A rebuild/removal can move rows between slices, even at the same final size.
            // Revisit conservatively next round instead of reading an invalid cursor.
            if (!entries.valid()) { waiting++; break; }
            if (!entries.hasNext()) break;
            var entry = entries.next();
            long k = entry.getLongKey();
            BlockState mine = Block.stateById(entry.getIntValue());
            if (!(mine.getBlock() instanceof StairBlock) || mine.getValue(StairBlock.HALF) != Half.BOTTOM) continue;
            p.set(k);
            if (l.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null) { waiting++; continue; }
            if (l.getBlockState(p) != mine) continue;                      // someone's since
            UNLOADED[0] = false;
            String to = CityRoofStairs.turned(id(mine), mine.getValue(StairBlock.FACING).getName(), p.getX(), p.getY(), p.getZ(), (x, y, z) -> ours(l, j, x, y, z));
            if (UNLOADED[0]) { waiting++; continue; }
            if (to == null) continue;
            Direction d = Direction.byName(to);
            if (d == null) continue;
            BlockState round = mine.setValue(StairBlock.FACING, d);
            if (!CampaignFarPreparation.setBlock(l, p, round, CampaignCityWork.FLAGS)) continue;
            j.placed.put(k, Block.getId(round));
            j.dirty = true;
            fixedHere++;
        }
        if (entries.valid() && entries.hasNext()) return;
        if (fixedHere > 0) RadarAddonMod.LOGGER.info("Campaign city {}: {} roof stairs laid back to front turned round{}", slot, fixedHere, waiting > 0 ? " (" + waiting + " stairs wait for their chunks)" : "");
        fixedRound += fixedHere;
        CLEAN[slot] = fixedHere == 0 && waiting == 0;
        entries = null;
        journal = null;
    }

    /** The next built town to go over (its journal read off the server thread when not in memory); after the last, a pause. */
    private static void start(ServerLevel l, CampaignCityData cd, long now) {
        if (loading != null) {
            if (!loading.isDone()) return;
            CampaignRoadJournal got;
            try { got = loading.join(); } catch (Exception ex) { got = null; RadarAddonMod.LOGGER.warn("Campaign city {}: its journal could not be read for the roof check: {}", slot, ex.toString()); }
            loading = null;
            if (got == null || cd.state[slot] != CampaignCityData.BUILT || CampaignCityBuild.undoing(slot)) { CLEAN[slot] = got == null; return; }
            begin(CampaignCityBuild.adopt(slot, got));
            return;
        }
        if (footprint != null) { checkFootprint(l, cd); return; }
        for (int k = slot + 1; k < CampaignCityData.SLOTS; k++) {
            if (cd.state[k] != CampaignCityData.BUILT || CampaignCityBuild.undoing(k) || CLEAN[k]) continue;
            slot = k;
            if (cd.doneChunks[k].isEmpty()) loadJournal(l); // legacy town without recorded coverage
            else {
                footprint = cd.doneChunks[k].iterator();
                checkFootprint(l, cd);
            }
            return;
        }
        if (fixedRound > 0) RadarAddonMod.LOGGER.info("Campaign cities: {} roof stairs laid back to front turned round this round", fixedRound);
        fixedRound = 0;
        slot = -1;
        resumeAt = now + PAUSE;
    }

    // No tickets. Distant sites with no loaded chunks are eligible again next round.
    private static void checkFootprint(ServerLevel l, CampaignCityData cd) {
        if (cd.state[slot] != CampaignCityData.BUILT || CampaignCityBuild.undoing(slot)) {
            footprint = null;
            return;
        }
        for (int i = 0; i < CHUNKS_PER_STEP; i++) {
            if (!footprint.hasNext()) { footprint = null; return; }
            long c;
            try { c = footprint.next(); }
            catch (java.util.ConcurrentModificationException changed) { footprint = null; return; }
            if (l.getChunkSource().getChunkNow(net.minecraft.world.level.ChunkPos.getX(c),
                    net.minecraft.world.level.ChunkPos.getZ(c)) != null) {
                footprint = null;
                loadJournal(l);
                return;
            }
        }
    }

    private static void loadJournal(ServerLevel l) {
        CampaignRoadJournal mem = CampaignCityBuild.journalIfLoaded(slot);
        if (mem != null) { begin(mem); return; }
        CampaignRoadJournal f = new CampaignRoadJournal(100 + slot);
        var path = f.file(l.getServer());
        loading = CompletableFuture.supplyAsync(() -> {
            f.read(path, true, new CampaignJournalPacer());
            return f;
        }, CampaignCityBuild.pool());
    }

    private static void begin(CampaignRoadJournal j) {
        journal = j;
        entries = j.placed.long2IntEntrySet().fastIterator();
        fixedHere = 0;
        waiting = 0;
    }

    /** The town's own block there, still as it placed it (its id), or null; a neighbour in an unloaded chunk marks the stair waiting. */
    private static String ours(ServerLevel l, CampaignRoadJournal j, int x, int y, int z) {
        long k = BlockPos.asLong(x, y, z);
        if (!j.placed.containsKey(k)) return null;
        if (l.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) { UNLOADED[0] = true; return null; }
        BlockState s = l.getBlockState(BlockPos.of(k));
        if (s.isAir() || Block.getId(s) != j.placed.get(k)) return null;
        return id(s);
    }

    private static String id(BlockState s) {
        return BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
    }

    static void clear() {
        java.util.Arrays.fill(CLEAN, false);
        slot = -1; footprint = null; fixedHere = 0; waiting = 0; fixedRound = 0; entries = null; journal = null; resumeAt = 0;
        if (loading != null) loading.cancel(true);
        loading = null;
    }
}
