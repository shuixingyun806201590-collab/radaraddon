package com.yourname.radaraddon.munition;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

/** Server thread only. Log the first 5 ms crossing per type, at most once every 5 s.
 * Entity split: movement/impact, then trail logic. Managed split: simulation, then collision. */
public enum BombTickCost {
    JDAM1, JDAM2, GLIDE, MANAGED_GLIDE;

    private static final org.slf4j.Logger LOG = com.mojang.logging.LogUtils.getLogger();
    private int tick, count;
    private long first, second, lastLog;

    public void entity(Level level, long start, long trail) {
        if (level instanceof ServerLevel server)
            record(server, trail - start, System.nanoTime() - trail);
    }

    public void record(ServerLevel level, long a, long b) {
        var server = level.getServer();
        if (!server.isSameThread()) return;
        int now = server.getTickCount();
        if (tick != now) {
            tick = now;
            count = 0;
            first = second = 0;
        }
        count++;
        first += a;
        second += b;
        if (first + second < 5_000_000L) return;
        long time = System.nanoTime();
        if (lastLog != 0 && time - lastLog < 5_000_000_000L) return;
        lastLog = time;
        LOG.info("[BombTickCost] {} tick={} samplesSoFar={} {}={}us {}={}us", name(), tick, count,
                this == MANAGED_GLIDE ? "simulation" : "entity", first / 1000,
                this == MANAGED_GLIDE ? "collision" : "trail", second / 1000);
    }
}
