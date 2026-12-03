package com.yourname.radaraddon.world;

import com.yourname.radaraddon.ai.AiFarKeep;
import com.yourname.radaraddon.vs2.VsPhysics;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunk;

/** Scope only nullable biome reads during our AI hull's random/weather chunk tick.
 * Vanilla LevelReader.getNoiseBiome falls back to its generator when this read returns null.
 * No empty block chunks, no tickets, no change to required reads or other entities. */
public final class AiShipBiomeReads {
    private static final ThreadLocal<ServerLevel> ACTIVE = new ThreadLocal<>();
    private static long skipped;
    private AiShipBiomeReads() {}

    public static ServerLevel enter(ServerLevel level, LevelChunk chunk) {
        ServerLevel previous = ACTIVE.get();
        boolean ours = false;
        if (level != null && chunk != null && VsPhysics.isLiveLevel(level) && level.getServer().isSameThread()) {
            var pos = chunk.getPos().getWorldPosition();
            Object ship = VsPhysics.isShipyardBlock(level, pos) ? VsPhysics.shipAt(level, pos) : null;
            ours = ship != null && AiFarKeep.holdsChunksFor(level, VsPhysics.shipId(ship));
        }
        if (ours) ACTIVE.set(level); else ACTIVE.remove();
        return previous;
    }

    public static void exit(ServerLevel previous) {
        if (previous == null) ACTIVE.remove(); else ACTIVE.set(previous);
    }

    public static boolean skip(ServerLevel level, int x, int z, ChunkStatus status, boolean create) {
        if (level == null || ACTIVE.get() != level || create || status != ChunkStatus.BIOMES) return false;
        if (level.getChunkSource().getChunkNow(x, z) != null) return false;
        skipped++;
        return true;
    }

    /** Diagnostic counter; server-thread reads only. */
    public static long skippedCount() { return skipped; }
}
