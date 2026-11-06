package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * RD-11 (user 11-06 screenshot: beside a road through a bamboo jungle, a grass, dirt, moss or sand block on top of every bamboo stalk):
 * the road's ground probe took the bamboo's top for the ground (CampaignRoadGround.floor, fixed: it goes down through bamboo, sugar
 * cane and cactus now), and the road's banks and verges laid their topsoil, fill and plants there. Roads already built keep them: this
 * takes them away. It reads each zone's road journal a slice a tick; a stack the road wrote of earth (dirt, grass, moss, podzol, sand,
 * gravel, terracotta, snow) and verge plants standing straight on such a plant, with nothing of the road over it, is put back as it
 * was (the journal's own block before: air, or the bamboo's top). Only loaded chunks (the rest on a later round); a block somebody
 * changed since is left alone; nothing under a road's deck is touched (the road would hang in the air). Server thread only.
 */
final class CampaignRoadPlantFix {
    private CampaignRoadPlantFix() {}

    /** Journal entries looked at a tick; how high a stack on a plant may be; a round over all zones, then this long a pause. */
    static final int PER_TICK = 2048, STACK = 12;
    static final long PAUSE = 6000;

    private static long[] keys;
    private static int zone, at, fixedThisRound;
    private static long resumeAt;

    static void tick(ServerLevel l, long now) {
        if (now < resumeAt) return;
        CampaignRoadJournal j = CampaignRoads.journal(l, zone);
        if (keys == null) { keys = j.placed.keySet().toLongArray(); at = 0; }
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int looked = 0;
        while (at < keys.length && looked < PER_TICK) {
            long k = keys[at++];
            looked++;
            if (!j.placed.containsKey(k)) continue;
            p.set(k);
            if (l.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null) continue;
            if (!CampaignRoadGround.tallPlant(l.getBlockState(p.below())) || !earth(Block.stateById(j.placed.get(k)))) continue;
            // the stack the road wrote on it: earth and plants, each one the road's and still as written
            long[] stack = new long[STACK];
            int n = 0;
            BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos().set(p);
            while (n < STACK) {
                long qk = q.asLong();
                if (!j.placed.containsKey(qk)) break;
                BlockState mine = Block.stateById(j.placed.get(qk)), cur = l.getBlockState(q);
                if (!earth(mine) || cur.getBlock() != mine.getBlock()) break;
                stack[n++] = qk;
                q.move(0, 1, 0);
            }
            if (n == 0) continue;
            BlockState over = l.getBlockState(q);                   // nothing of the road over it (its deck would hang in the air)
            if (j.placed.containsKey(q.asLong()) || !(over.isAir() || CampaignRoadGround.tallPlant(over) || over.canBeReplaced())) continue;
            for (int i = n - 1; i >= 0; i--) if (j.restore(l, stack[i])) fixedThisRound++;   // from the top down (sand would fall)
        }
        if (at < keys.length) return;
        keys = null;
        zone = (zone + 1) % CampaignRoads.ZONES;
        if (zone == 0) {
            if (fixedThisRound > 0) RadarAddonMod.LOGGER.info("Campaign roads: {} blocks the roads had laid on bamboo, sugar cane or cactus taken away", fixedThisRound);
            fixedThisRound = 0;
            resumeAt = now + PAUSE;
        }
    }

    /** What the road's banks and verges lay: earth of the ground, its topsoil, verge plants. */
    static boolean earth(BlockState s) {
        return s.is(BlockTags.DIRT) || s.is(BlockTags.SAND) || s.is(Blocks.GRAVEL) || s.is(BlockTags.TERRACOTTA) || s.is(Blocks.SNOW)
                || s.is(Blocks.SNOW_BLOCK) || CampaignNatural.plant(s);
    }

    static void clear() {
        keys = null;
        zone = 0; at = 0; fixedThisRound = 0; resumeAt = 0;
    }
}
