package com.yourname.radaraddon.radar;

import com.yourname.radaraddon.sensor.IlluminateKind;
import com.yourname.radaraddon.sensor.IlluminatePulse;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** RWR / SARH / pitbull illumination events keyed by target ship. */
public final class SensorIlluminateIndex {
    private static final Map<ResourceKey<Level>, Map<Long, IlluminatePulse>> BY_SHIP = new ConcurrentHashMap<>();
    private static final int TTL = 40;

    private SensorIlluminateIndex() {}

    public static void publish(ServerLevel sl, IlluminatePulse pulse) {
        if (sl == null || pulse == null || pulse.targetId == 0) return;
        BY_SHIP.computeIfAbsent(sl.dimension(), k -> new ConcurrentHashMap<>())
                // Same or higher rank refreshes: keeping the older equal pulse let a steady 20-tick lock expire at TTL and blink off.
                .merge(pulse.targetId, pulse, (a, b) -> a.rank() > b.rank() && b.tick - a.tick <= TTL ? a : b);
    }

    public static void publish(ServerLevel sl, long targetId, long sourceId, IlluminateKind kind,
                               double heading, float power) {
        if (sl == null) return;
        publish(sl, new IlluminatePulse(targetId, sourceId, kind, heading, power, sl.getGameTime()));
    }

    public static IlluminatePulse highest(ServerLevel sl, long shipId) {
        if (sl == null || shipId == 0) return null;
        Map<Long, IlluminatePulse> map = BY_SHIP.get(sl.dimension());
        if (map == null) return null;
        IlluminatePulse p = map.get(shipId);
        if (p == null) return null;
        if (sl.getGameTime() - p.tick > TTL) {
            map.remove(shipId);
            return null;
        }
        return p;
    }

    public static void prune(ServerLevel sl) {
        if (sl == null) return;
        Map<Long, IlluminatePulse> map = BY_SHIP.get(sl.dimension());
        if (map == null) return;
        long now = sl.getGameTime();
        map.entrySet().removeIf(e -> now - e.getValue().tick > TTL);
    }

    public static byte kindByte(IlluminatePulse p) {
        if (p == null) return 0;
        return (byte) switch (p.kind) {
            case SEARCH -> 1;
            case TRACK -> 2;
            case SARH -> 3;
            case PITBULL -> 4;
            default -> 0;
        };
    }
}
