package com.yourname.radaraddon.network;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

/** 轻量 C2S 限频；弱引用玩家，退服后不会留下永久表项。 */
public final class NetworkPacketThrottle {
    private static final int MAX_POSITIONS_PER_PLAYER = 64;
    private static final long STALE_TICKS = 200L;
    private static final Map<ServerPlayer, Map<Long, Long>> REQUEST_SYNC = new WeakHashMap<>();

    private NetworkPacketThrottle() {}

    public static boolean allowRequestSync(ServerPlayer player, BlockPos pos, long now, long cooldownTicks) {
        if (player == null || pos == null) return false;
        long cooldown = Math.max(1L, cooldownTicks);
        synchronized (REQUEST_SYNC) {
            Map<Long, Long> byPos = REQUEST_SYNC.computeIfAbsent(player, p -> new HashMap<>());
            byPos.entrySet().removeIf(e -> now - e.getValue() > STALE_TICKS);
            long key = pos.asLong();
            Long previous = byPos.get(key);
            if (previous != null && now - previous < cooldown) return false;
            if (byPos.size() >= MAX_POSITIONS_PER_PLAYER && !byPos.containsKey(key)) {
                Long oldestKey = null;
                long oldestTick = Long.MAX_VALUE;
                for (Map.Entry<Long, Long> entry : byPos.entrySet()) {
                    if (entry.getValue() < oldestTick) {
                        oldestTick = entry.getValue();
                        oldestKey = entry.getKey();
                    }
                }
                if (oldestKey != null) byPos.remove(oldestKey);
            }
            byPos.put(key, now);
            return true;
        }
    }
}
