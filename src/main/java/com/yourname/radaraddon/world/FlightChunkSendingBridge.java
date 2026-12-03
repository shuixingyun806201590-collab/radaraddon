package com.yourname.radaraddon.world;

import com.yourname.radaraddon.RadarAddonMod;
import java.lang.reflect.Field;
import java.util.Map;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;

/** Optional Chunk Sending 4.x adapter. Its map remains the sole owner of pending sends and packet caching. */
final class FlightChunkSendingBridge {
    private static Field pending;
    private static boolean checked, compatible;
    private FlightChunkSendingBridge() {}

    static boolean available() {
        if (!checked) {
            checked = true;
            if (!"chunksending".equals(ChunkSendSpread.pacerMod())) return false;
            String version = net.minecraftforge.fml.ModList.get().getModContainerById("chunksending")
                    .map(c -> c.getModInfo().getVersion().toString()).orElse("");
            if (!"1.20.1-4.1".equals(version)) {
                RadarAddonMod.LOGGER.warn("[CHUNK-R1] Chunk Sending {} has not been verified; adaptive radius yields to it", version);
                return false;
            }
            try {
                boolean contract = false;
                for (Class<?> c : ServerPlayer.class.getInterfaces())
                    if (c.getName().equals("com.chunksending.chunk.IChunksendingPlayer")) contract = true;
                pending = ServerPlayer.class.getDeclaredField("chunksToSend");
                if (!contract || pending.getType() != Map.class) return false;
                pending.setAccessible(true);
                compatible = true;
            } catch (ReflectiveOperationException | RuntimeException ex) {
                RadarAddonMod.LOGGER.warn("[CHUNK-R1] Chunk Sending adapter unavailable; its original dispatch is retained", ex);
            }
        }
        return compatible;
    }

    @SuppressWarnings("unchecked")
    static boolean install(ServerPlayer p) {
        if (!available()) return false;
        try {
            Object value = pending.get(p);
            if (value instanceof FlightChunkSendingMap) return true;
            // Do not wrap some other compatibility mod's queue or infer its semantics.
            if (value == null || value.getClass() != java.util.HashMap.class) return false;
            pending.set(p, new FlightChunkSendingMap(p, (Map<ChunkPos, Object>) value));
            RadarAddonMod.LOGGER.info("[CHUNK-R1] terrain selection attached to Chunk Sending; one pending map, original packet cache and dispatch retained");
            return true;
        } catch (ReflectiveOperationException | RuntimeException ex) {
            RadarAddonMod.LOGGER.warn("[CHUNK-R1] cannot attach terrain selection to Chunk Sending; player unchanged", ex);
            return false;
        }
    }

    static void removePending(ServerPlayer p, ChunkPos pos) {
        if (!available()) return;
        try { ((Map<?, ?>) pending.get(p)).remove(pos); }
        catch (IllegalAccessException ex) { throw new IllegalStateException("Chunk Sending queue became inaccessible", ex); }
    }

    static int queued(ServerPlayer p) {
        if (!available()) return 0;
        try { return ((Map<?, ?>) pending.get(p)).size(); }
        catch (IllegalAccessException ex) { return -1; }
    }

    static int readyQueued(ServerPlayer p) {
        if (!available()) return 0;
        try {
            int ready = 0;
            // entrySet is the original owner's complete map, not the per-tick selection returned by keySet.
            for (var entry : ((Map<?, ?>) pending.get(p)).entrySet()) {
                ChunkPos pos = (ChunkPos) entry.getKey();
                // keySet deliberately holds future rings. Counting those here would
                // make expansion wait for packets that cannot be selected until expansion.
                if (FlightChunkRadius.inCurrentTerrainRing(p, pos.x, pos.z)
                        && p.serverLevel().getChunkSource().getChunkNow(pos.x, pos.z) != null) ready++;
            }
            return ready;
        } catch (IllegalAccessException ex) { return -1; }
    }
}
