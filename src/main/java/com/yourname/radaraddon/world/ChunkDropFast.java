package com.yourname.radaraddon.world;

import com.yourname.radaraddon.RadarAddonMod;
import net.minecraft.world.level.ChunkPos;

/**
 * ChunkMap.isChunkToRemove without asking c2me's toDrop set when the answer is certain (PERF-1, spark w3zWH1LOrx 10-27).
 * <p>
 * c2me replaces vanilla's toDrop LongOpenHashSet with its LongHashSet, a boxed java.util.HashSet&lt;Long&gt;. Long.hashCode of a
 * chunk key is x ^ z, so whole areas share buckets, the buckets turn into trees, and every lookup boxes, hashes and walks a
 * tree (HashMap.TreeNode.find). ChunkTicketTracker.getLevel asks it for every neighbour ticket propagation reads:
 * isChunkToRemove alone took 4.7 % of the server thread, a quarter of all ticket propagation.
 * <p>
 * Vanilla ChunkMap.updateChunkScheduling puts a position in toDrop only together with a holder whose new level is past
 * ChunkLevel.MAX_LEVEL, and takes it out when the level comes back; processUnloads drops holder and entry together. So a
 * position without a holder, or whose holder is at a loaded level, is not in toDrop: the mixin answers false for those and asks
 * the set only about holders past MAX_LEVEL. Self-check: the first {@link #WARMUP} of those answers, then one in
 * {@link #SAMPLE_EVERY}, still go to the set and are compared; a true there logs once and asks the set again for the rest of
 * the session. Off switch: {@code -Dradaraddon.dropFast=false}. Top-level (ticket propagation path).
 */
public final class ChunkDropFast {
    static final int WARMUP = 1 << 16, SAMPLE_EVERY = 1024;
    private static volatile boolean enabled = !"false".equalsIgnoreCase(System.getProperty("radaraddon.dropFast"));
    /** Answers asked for (server thread; a lost increment only shifts a sample). */
    private static long asked;

    private ChunkDropFast() {}

    public static boolean enabled() {
        return enabled;
    }

    /** True: let the set answer this one and compare (mismatch); false: answer false without the set. */
    public static boolean checkNow() {
        long n = asked++;
        return n < WARMUP || n % SAMPLE_EVERY == 0;
    }

    /** The set holds a position the rule calls not queued: back to the set for the session. */
    public static void mismatch(long pos, int level) {
        if (!enabled) return;
        enabled = false;
        RadarAddonMod.LOGGER.warn("[ChunkDropFast] toDrop holds chunk [{}, {}] whose holder is at level {}; asking the set again from now on",
                ChunkPos.getX(pos), ChunkPos.getZ(pos), level);
    }
}
