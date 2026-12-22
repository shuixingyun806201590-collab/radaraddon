package com.yourname.radaraddon.campaign;

import com.verr1.taov.unstable.management.AIPool;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.vs2.VsPhysics;
import java.lang.reflect.Method;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkStatus;

/** Only for a *new*, unowned single-block TAOV claim. No region/forced ticket on any ship. */
final class CampaignBlankPreparation {
    private Method start;
    private ChunkPos destination;
    private CompletableFuture<?> inFlight;
    private boolean compatibility;
    private long requested;

    private static Method dispatcher() throws NoSuchMethodException {
        // The public main-thread wrapper managedBlocks on the result. Invoke its
        // scheduling half and return to the tick loop without waiting.
        for (String name : new String[]{"m_8456_", "getChunkFutureMainThread"}) {
            try {
                Method m = ServerChunkCache.class.getDeclaredMethod(name, int.class, int.class, ChunkStatus.class, boolean.class);
                if (m.getReturnType() == CompletableFuture.class && m.trySetAccessible()) return m;
            } catch (NoSuchMethodException next) { /* other mappings */ }
        }
        throw new NoSuchMethodException("ServerChunkCache.getChunkFutureMainThread");
    }

    boolean ready(ServerLevel level, long now, boolean essential) {
        if (compatibility) return essential;
        if (inFlight != null && !inFlight.isDone() && now - requested < 120) return false;
        inFlight = null;
        try {
            ServerChunkCache cache = level.getChunkSource();
            if (start == null) start = dispatcher();
            var pos = AIPool.SIMPLE_CREATE_POSITION;
            BlockPos source = BlockPos.containing(pos.x(), pos.y(), pos.z());
            if (VsPhysics.isShipyardBlock(level, source)) return false;
            ChunkPos from = new ChunkPos(source);
            ChunkPos next = VsPhysics.previewBlankClaim(level);
            if (next == null) throw new IllegalStateException("unknown VS allocator");
            if (!next.equals(destination)) {
                if (VsPhysics.shipAt(level, next.getMiddleBlockPosition(96)) != null) return false;
                destination = next;
            }
            // Stage the slow destination first. A different mod can allocate a
            // ship between turns: re-read the allocator above on EVERY decision.
            ChunkPos need = cache.getChunkNow(next.x, next.z) == null ? next :
                    cache.getChunkNow(from.x, from.z) == null ? from : null;
            if (need == null) return true;
            requested = now;
            inFlight = (CompletableFuture<?>) start.invoke(cache, need.x, need.z, ChunkStatus.FULL, true);
            return false;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            compatibility = true;
            RadarAddonMod.LOGGER.warn("[Hull84] no compatible blank preview; use TAOV on demand only", unavailable);
            return false;
        }
    }

    boolean compatible() { return !compatibility; }
    void clear() { inFlight = null; destination = null; }
}
