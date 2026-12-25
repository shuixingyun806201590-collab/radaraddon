package com.yourname.radaraddon.beampd;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;

/** One non-renewable anti-shell window per AI hull. Server thread only. */
final class BeamPdSalvo {
    static final int MIN_ROUNDS = 4;
    private static final int ACTIVE = 5 * 20, COOLDOWN = 8 * 20;
    private static final IdentityHashMap<ServerLevel, Map<Long, Long>> DEADLINES = new IdentityHashMap<>();
    private long hull, readyAt;

    static void unload(ServerLevel level) {
        DEADLINES.remove(level);
    }

    private static boolean current(long deadline, long now) {
        return deadline > now && deadline - now <= ACTIVE + COOLDOWN;
    }

    // Keep the shared state only for vehicles that have actually opened a window.
    private void publish(ServerLevel level, long now) {
        var ships = DEADLINES.computeIfAbsent(level, key -> new HashMap<>());
        ships.values().removeIf(t -> !current(t, now));
        ships.put(hull, readyAt);
    }

    /** Restore a saved deadline only onto the same hull. Other turrets adopt it on their next tick. */
    boolean sync(ServerLevel level, long owner, long now) {
        var ships = DEADLINES.get(level);
        long shared = ships == null ? 0 : ships.getOrDefault(owner, 0L);
        if (current(shared, now)) {
            if (hull == owner && readyAt == shared) return false;
            hull = owner;
            readyAt = shared;
            return true;
        }
        if (hull == owner && current(readyAt, now)) {
            publish(level, now);
        } else {
            hull = owner;
            readyAt = 0;
        }
        return false;
    }

    boolean active(long now) {
        return current(readyAt, now) && readyAt - now > COOLDOWN;
    }

    boolean ready(long now) {
        return !current(readyAt, now);
    }

    void open(ServerLevel level, long now) {
        if (!ready(now)) return;
        readyAt = now + ACTIVE + COOLDOWN;
        publish(level, now);
    }

    void save(CompoundTag tag) {
        if (readyAt == 0) return;
        tag.putLong("PdShellHull", hull);
        tag.putLong("PdShellReady", readyAt);
    }

    void load(CompoundTag tag) {
        hull = tag.getLong("PdShellHull");
        readyAt = tag.getLong("PdShellReady");
    }
}
