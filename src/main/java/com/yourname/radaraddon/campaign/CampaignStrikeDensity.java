package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.campaign.city.CityHeights;
import com.yourname.radaraddon.company.strike.StrikeFootprint;
import com.yourname.radaraddon.company.strike.StrikeTarget;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.BitSet;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** 取实际建城记录，不从地形高度或规划图猜测建筑。每个城槽至多保留一张稀疏位图。 */
public final class CampaignStrikeDensity {
    private static final int STEP = StrikeFootprint.STEP;
    private static final CampaignStrikeDensity[] CACHE = new CampaignStrikeDensity[CampaignCityData.SLOTS];
    private static CompletableFuture<CampaignStrikeDensity> pending;
    private static int slot, next;
    private final int x0, z0, size;
    private final CityHeights ground;
    private final BitSet columns;

    private CampaignStrikeDensity(int cx, int cz, int radius, CityHeights ground) {
        this.ground = ground;
        x0 = cx - radius;
        z0 = cz - radius;
        size = (radius * 2) / STEP + 1;
        columns = new BitSet(size * size);
    }

    public static void clear() {
        if (pending != null) pending.cancel(false);
        pending = null;
        Arrays.fill(CACHE, null);
        next = 0;
    }

    /** 冷档只允许一个后台读任务，读完即释放整份日志。主线程不读文件、不等工作线程。 */
    public static void prepare(ServerLevel level) {
        CampaignCityData cd = CampaignCityData.get(level);
        if (pending != null) {
            if (!pending.isDone()) return;
            try {
                var result = pending.join();
                if (cd.heights[slot] == result.ground) CACHE[slot] = result;
            } catch (CompletionException failure) {
                RadarAddonMod.LOGGER.warn("城市 {} 建筑密度暂不可用", slot, failure);
            }
            pending = null;
        }
        for (int i = 0; i < CACHE.length; i++) {
            int k = next;
            next = (next + 1) % CACHE.length;
            if (CACHE[k] != null && CACHE[k].ground != cd.heights[k]) CACHE[k] = null;
            if (CACHE[k] != null || cd.radius[k] < 1 || cd.radius[k] > 2048
                    || !CampaignStrikeSites.validTarget(level, k) || CampaignCityBuild.journalIfLoaded(k) != null) continue;
            var result = new CampaignStrikeDensity(cd.x[k], cd.z[k], cd.radius[k], cd.heights[k]);
            var journal = new CampaignRoadJournal(100 + k);
            Path file = journal.file(level.getServer());
            slot = k;
            pending = CompletableFuture.supplyAsync(() -> {
                journal.read(file, true, new CampaignJournalPacer());
                result.index(journal);
                return result;
            }, CampaignCityBuild.pool());
            return;
        }
    }

    private int index(int x, int z) {
        if (x < x0 || z < z0 || (x - x0) / STEP >= size || (z - z0) / STEP >= size) return -1;
        return (z - z0) / STEP * size + (x - x0) / STEP;
    }

    private void index(CampaignRoadJournal journal) {
        for (var it = journal.placed.long2IntEntrySet().fastIterator(); it.hasNext();) {
            var entry = it.next();
            long p = entry.getLongKey();
            int x = BlockPos.getX(p), z = BlockPos.getZ(p);
            if (x % STEP != 0 || z % STEP != 0) continue;
            int id = index(x, z);
            if (id < 0 || columns.get(id)) continue;
            int h = BlockPos.getY(p) - ground.ground(x, z);
            if (h >= 3 && h <= 32 && structural(Block.stateById(entry.getIntValue()))) columns.set(id);
        }
    }

    private static boolean structural(BlockState state) {
        return !state.isAir() && state.getFluidState().isEmpty() && !state.is(BlockTags.LEAVES)
                && !state.is(BlockTags.LOGS) && !state.is(BlockTags.DIRT) && !state.is(BlockTags.BASE_STONE_OVERWORLD)
                && state.blocksMotion();
    }

    /** 已加载区块以现场为准。未加载区块只能依靠实际写入的建筑柱。 */
    public static boolean valid(ServerLevel level, StrikeTarget t) {
        if (t == null || !CampaignStrikeSites.validTarget(level, t.slot)) return false;
        CampaignCityData cd = CampaignCityData.get(level);
        int k = t.slot;
        if (cd.x[k] != t.cityX || cd.z[k] != t.cityZ || cd.radius[k] != t.cityRadius) return false;
        var journal = CampaignCityBuild.journalIfLoaded(k);
        var survey = CACHE[k];
        var pos = new BlockPos.MutableBlockPos();
        return StrikeFootprint.sufficient(t, (x, z) -> {
            if (!cd.doneChunks[k].contains(ChunkPos.asLong(x >> 4, z >> 4))) return 0;
            var chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
            if (chunk == null && journal == null) {
                if (survey == null || survey.ground != cd.heights[k]) return 0;
                int id = survey.index(x, z);
                return id >= 0 && survey.columns.get(id) ? 1 : 0;
            }
            int base = cd.heights[k].ground(x, z);
            for (int y = base + 3; y <= base + 32; y++) {
                if (chunk != null) {
                    if (structural(chunk.getBlockState(pos.set(x, y, z)))) return 1;
                } else {
                    int state = journal.placed.get(BlockPos.asLong(x, y, z));
                    if (state >= 0 && structural(Block.stateById(state))) return 1;
                }
            }
            return 0;
        });
    }
}
