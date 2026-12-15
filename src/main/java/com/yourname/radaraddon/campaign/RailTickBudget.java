package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import it.unimi.dsi.fastutil.longs.Long2LongLinkedOpenHashMap;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

/** Admission only. Never replace a missing rail with air, or interrupt a graph mutation. */
public final class RailTickBudget {
    private static final WeakHashMap<ServerLevel, RailTickBudget> LEVELS = new WeakHashMap<>();
    private final Long2LongLinkedOpenHashMap pending = new Long2LongLinkedOpenHashMap();
    private long tick = Long.MIN_VALUE, start, spent, peak, nextReport;
    private int ran, delayed, cold, total;
    private static final int MAX_KEYS = 8192;

    public static boolean defer(ServerLevel level, BlockPos pos, BlockState state) {
        if (!VS2ReflectionHelper.isLiveMinecraftLevel(level) || !level.getServer().isSameThread()
                || level.getServer().getLevel(level.dimension()) != level) return false;
        int axes = CampaignRailBlocks.axes(state);
        if (axes == 0) return false; // portals and unfamiliar shapes
        RailTickBudget budget = LEVELS.computeIfAbsent(level, ignored -> new RailTickBudget());
        long now = level.getGameTime();
        if (budget.tick != now) budget.begin(now);
        long key = pos.asLong();
        boolean queued = budget.pending.containsKey(key);
        boolean saturated = budget.ran >= 32 || budget.spent >= 2_000_000L;
        boolean wait = !saturated && !queued && budget.pending.size() < MAX_KEYS && approachingFrontier(level, pos, state, axes);
        int delay = budget.delay(key, now, saturated, wait);
        if (delay > 0) {
            // Vanilla stores and deduplicates scheduled ticks and rechecks the block on delivery.
            level.scheduleTick(pos, state.getBlock(), delay,
                    queued && now - budget.pending.get(key) >= 40
                            ? net.minecraft.world.ticks.TickPriority.HIGH : net.minecraft.world.ticks.TickPriority.NORMAL);
            return true;
        }
        budget.start = System.nanoTime();
        budget.ran++;
        budget.total++;
        return false;
    }

    public static void completed(ServerLevel level) {
        if (!level.getServer().isSameThread()) return;
        RailTickBudget budget = LEVELS.get(level);
        if (budget == null || budget.start == 0) return;
        long time = System.nanoTime() - budget.start;
        budget.start = 0;
        budget.spent += time;
        budget.peak = Math.max(budget.peak, time);
        if (time >= 50_000_000L && budget.peak == time)
            RadarAddonMod.LOGGER.info("[RailBudget] slow track tick={} elapsedMs={}",budget.tick,time/1_000_000L);
    }

    private void begin(long now) {
        tick = now;
        ran = 0;
        start = spent = 0;
        while (!pending.isEmpty() && now - pending.get(pending.firstLongKey()) > 200) pending.removeFirstLong();
        if (now >= nextReport) {
            if (delayed != 0) RadarAddonMod.LOGGER.info("[RailBudget] ran={} requeued={} cold={} pending={} peakUs={}",total,delayed,cold,pending.size(),peak/1000);
            peak = 0;
            nextReport = now + 200;
            total = delayed = cold = 0;
        }
    }

    int delay(long key, long now, boolean saturated, boolean frontier) {
        boolean queued = pending.containsKey(key);
        if (saturated || (!queued && frontier)) {
            if (!queued && pending.size() < MAX_KEYS) pending.put(key,now);
            delayed++;
            if (!saturated) cold++;
            // Spread large deliveries. A cold retry always gets a chance even at the edge of the world.
            return (saturated ? 1 : 8) + ((int)(key ^ (key >>> 32) ^ (key >>> 12)) & 3);
        }
        pending.remove(key);
        return 0;
    }

    private static boolean approachingFrontier(ServerLevel level, BlockPos pos, BlockState state, int axes) {
        BlockPos.MutableBlockPos step = new BlockPos.MutableBlockPos();
        for (int axis = 1; axis <= 8; axis <<= 1) {
            if ((axes & axis) == 0) continue;
            int dx = axis == 2 ? 0 : 1, dz = axis == 1 ? 0 : axis == 8 ? -1 : 1;
            if (cold(level,pos,state,step,dx,dz) || cold(level,pos,state,step,-dx,-dz)) return true;
        }
        return false;
    }

    // Inspect only existing chunks. This is a hint, never a substitute for Create's full graph walk.
    private static boolean cold(ServerLevel level, BlockPos pos, BlockState state, BlockPos.MutableBlockPos step, int dx, int dz) {
        LevelChunk chunk = null;
        int x=pos.getX(), z=pos.getZ();
        for (int i=0;i<48;i++) {
            x+=dx; z+=dz;
            if (chunk == null || (x>>4)!=chunk.getPos().x || (z>>4)!=chunk.getPos().z) {
                chunk=level.getChunkSource().getChunkNow(x>>4,z>>4);
                if (chunk==null) return true;
            }
            if (chunk.getBlockState(step.set(x,pos.getY(),z)).getBlock()!=state.getBlock()) break;
        }
        return false;
    }
}
