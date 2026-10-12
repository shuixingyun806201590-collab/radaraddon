package com.yourname.radaraddon.guidance;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 同 tick、同 track 的预测点/速度只算一次，多弹复用。
 */
public final class SharedTargetPredict {

    private static final Map<String, SharedTargetPredictSnap> CACHE = new ConcurrentHashMap<>();

    private SharedTargetPredict() {}

    private static String key(ResourceKey<Level> dim, long trackId, long gameTime) {
        return dim.location() + "|" + trackId + "|" + gameTime;
    }

    public static SharedTargetPredictSnap getOrCompute(ServerLevel level, long trackId, long shipId,
                                        java.util.function.Supplier<SharedTargetPredictSnap> compute) {
        long gt = level.getGameTime();
        String k = key(level.dimension(), trackId != 0 ? trackId : shipId, gt);
        SharedTargetPredictSnap hit = CACHE.get(k);
        if (hit != null && hit.gameTime() == gt) return hit;
        SharedTargetPredictSnap s = compute.get();
        if (s != null) CACHE.put(k, s);
        // 轻量清旧：隔一会整表清（gameTime 变了自然 miss）
        if ((gt & 31L) == 0L && CACHE.size() > 512) {
            CACHE.entrySet().removeIf(e -> e.getValue().gameTime() < gt - 2);
        }
        return s;
    }

    public static void clearDimension(ResourceKey<Level> dim) {
        String prefix = dim.location().toString() + "|";
        CACHE.keySet().removeIf(k -> k.startsWith(prefix));
    }
}
