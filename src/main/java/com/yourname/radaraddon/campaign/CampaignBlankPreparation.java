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
    private int attempts, conflicts;
    private long retryAfter;
    private boolean compatibility;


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

    private boolean conflict(long now, String reason) {
        // An unsafe preview must never fall through to the timeout path.
        // Stop polling VS every tick, even when forecast renews demand.
        if ((conflicts++ % 30) == 0)
            RadarAddonMod.LOGGER.warn("[Hull84] waiting for safe blank claim: {}", reason);
        retryAfter = now + 20;
        clear();
        return false;
    }

    boolean ready(ServerLevel level, boolean essential) {
        long now = level.getGameTime();
        if (now < retryAfter) return false;
        try {
            ServerChunkCache cache = level.getChunkSource();
            var pos = AIPool.SIMPLE_CREATE_POSITION;
            BlockPos source = BlockPos.containing(pos.x(), pos.y(), pos.z());
            if (VsPhysics.isShipyardBlock(level, source)) return conflict(now, "source in shipyard");
            if (compatibility) return essential;
            if (start == null) start = dispatcher();
            ChunkPos from = new ChunkPos(source);
            ChunkPos next = VsPhysics.previewBlankClaim(level);
            if (next == null) throw new IllegalStateException("unknown VS allocator");
            if (VsPhysics.shipAt(level, next.getMiddleBlockPosition(96)) != null)
                return conflict(now, "claim occupied");
            conflicts = 0;
            if (!next.equals(destination)) {
                attempts = 0;
                destination = next;
            }
            // Relocation updates neighbours on BOTH sides of the move. The default
            // source sits exactly at (0,0) in local coordinates. DriveByWire and
            // vanilla neighbour notifications can therefore read across a corner.
            int dx = edge(source.getX()), dz = edge(source.getZ());
            // TAOV discards the blank into the pool by repairing its previous
            // bounds, padded by 16 on each side (AISchematic.createToIterate).
            // Each relative chunk is offset by the actual block, not rounded to
            // a chunk. An off-grid creation origin needs the last positive edge.
            int mx = (source.getX() & 15) == 0 ? 1 : 2;
            int mz = (source.getZ() & 15) == 0 ? 1 : 2;
            if (yard(cache, next, mx, mz, false) && loaded(cache, from, dx, dz)) {
                attempts = 0;
                return true;
            }
            // UNKNOWN is deliberately short lived. Refresh the complete footprint
            // together; vanilla reuses each holder future. Keep no callbacks.
            if (++attempts > 100) {
                attempts = 0;
                RadarAddonMod.LOGGER.warn("[Hull84] source/claim not ready after 100 attempts, demand={}", essential);
                return essential;
            }
            yard(cache, next, mx, mz, true);
            refresh(cache, from, dx, dz);
            return false;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            compatibility = true;
            RadarAddonMod.LOGGER.warn("[Hull84] no compatible blank preview; use TAOV on demand only", unavailable);
            return false;
        }
    }

    static int edge(int block) {
        int x = block & 15;
        return x < 2 ? -1 : x >= 14 ? 1 : 0;
    }

    private boolean yard(ServerChunkCache cache, ChunkPos pos, int mx, int mz, boolean refresh)
            throws ReflectiveOperationException {
        for (int x = pos.x - 1; x <= pos.x + mx; x++)
            for (int z = pos.z - 1; z <= pos.z + mz; z++) {
                if (refresh) start.invoke(cache, x, z, ChunkStatus.FULL, true);
                else if (cache.getChunkNow(x, z) == null) return false;
            }
        return true;
    }

    private static boolean loaded(ServerChunkCache cache, ChunkPos pos, int dx, int dz) {
        for (int i = 0; i <= Math.abs(dx); i++)
            for (int j = 0; j <= Math.abs(dz); j++)
                if (cache.getChunkNow(pos.x + i * dx, pos.z + j * dz) == null) return false;
        return true;
    }

    private void refresh(ServerChunkCache cache, ChunkPos pos, int dx, int dz) throws ReflectiveOperationException {
        for (int i = 0; i <= Math.abs(dx); i++)
            for (int j = 0; j <= Math.abs(dz); j++)
                start.invoke(cache, pos.x + i * dx, pos.z + j * dz, ChunkStatus.FULL, true);
    }

    boolean compatible() { return !compatibility; }
    void clear() { attempts = 0; destination = null; }
}
