package com.yourname.radaraddon.vs2;

import com.yourname.radaraddon.RadarAddonMod;
import java.lang.reflect.Method;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ImposterProtoChunk;
import net.minecraft.world.level.chunk.LevelChunk;

/** Reads already completed shipyard data, including chunks below the FULL ticket threshold.
 * Never schedules generation, adds tickets, joins futures, or retains chunks between calls. */
final class ShipLoadedChunk {
    private static Method visible;
    private static boolean broken;

    private ShipLoadedChunk() {}

    static LevelChunk find(ServerLevel level, int x, int z) {
        if (!level.getServer().isSameThread()) return null;
        LevelChunk full = level.getChunkSource().getChunkNow(x, z);
        if (full != null) return full;
        if (broken || !VS2ReflectionHelper.isOfficialShipyardChunk(level, x, z)) return null;
        try {
            if (visible == null) {
                for (String name : new String[]{"getVisibleChunkIfPresent", "m_140327_"}) {
                    try {
                        visible = ChunkMap.class.getDeclaredMethod(name, long.class);
                        visible.setAccessible(true);
                        break;
                    } catch (NoSuchMethodException nextName) { }
                }
                if (visible == null) throw new NoSuchMethodException("ChunkMap visible holder");
            }
            ChunkHolder holder = (ChunkHolder) visible.invoke(level.getChunkSource().chunkMap, ChunkPos.asLong(x, z));
            if (holder == null) return null;
            var available = holder.getLastAvailable();
            if (available instanceof LevelChunk chunk) return chunk;
            if (available instanceof ImposterProtoChunk proxy) return proxy.getWrapped();
            return null; // An unfinished terrain protochunk is not a completed ship hull.
        } catch (ReflectiveOperationException | RuntimeException failure) {
            broken = true;
            RadarAddonMod.LOGGER.warn("[ShipRay] completed shipyard chunk lookup unavailable", failure);
            return null;
        }
    }
}
