package com.yourname.radaraddon.logistics;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * One clock per save. Owners keep their original deadlines, including signed
 * payment receipts. A toggle never modifies inventory or recreates an order.
 */
public final class FastCd extends SavedData {
    public static final int TICKS = 100;
    private static final int MILLIS = 5000;
    private boolean active;
    private long sinceTick, sinceMs;
    private long completedTick = Long.MIN_VALUE, completedMs = Long.MIN_VALUE;

    public static FastCd get(ServerLevel level) {
        return level.getServer().overworld().getDataStorage()
                .computeIfAbsent(FastCd::load, FastCd::new, "radaraddon_fastcd");
    }
    public static boolean enabled(ServerLevel level) { return get(level).active; }
    public static int ticks(ServerLevel level, int nominal) { return get(level).ticks(nominal); }
    public static long deadline(ServerLevel level, long due, int nominal) {
        return get(level).deadline(due, nominal);
    }
    public boolean enabled() { return active; }
    public int ticks(int nominal) { return active ? Math.min(TICKS, nominal) : nominal; }
    public int seconds(int nominal) { return active ? Math.min(TICKS / 20, nominal) : nominal; }
    public long deadline(long due, long nominal) {
        return adjusted(due, nominal, TICKS, sinceTick, completedTick);
    }
    long millisDeadline(long due, long nominal) {
        return adjusted(due, nominal, MILLIS, sinceMs, completedMs);
    }

    private long adjusted(long due, long nominal, int cap, long since, long completed) {
        if (due <= 0 || nominal <= cap) return due;
        long start = due - nominal;
        // A service whose five seconds elapsed before 'off' stays finished,
        // even if its owner was unloaded. Retain a positive timestamp for paid receipts.
        if (start <= completed) return Math.min(due, completed + cap);
        return active ? Math.min(due, Math.max(since, start) + cap) : due;
    }

    void set(boolean on, long tick, long ms) {
        if (active == on) return;
        if (on) {
            sinceTick = tick;
            sinceMs = ms;
        } else {
            if (tick - sinceTick >= TICKS) completedTick = Math.max(completedTick, tick - TICKS);
            if (ms - sinceMs >= MILLIS) completedMs = Math.max(completedMs, ms - MILLIS);
        }
        active = on;
        setDirty();
    }

    @Override public CompoundTag save(CompoundTag tag) {
        tag.putBoolean("active", active);
        tag.putLong("sinceTick", sinceTick);
        tag.putLong("sinceMs", sinceMs);
        tag.putLong("completedTick", completedTick);
        tag.putLong("completedMs", completedMs);
        return tag;
    }
    static FastCd load(CompoundTag tag) {
        var clock = new FastCd();
        clock.active = tag.getBoolean("active");
        clock.sinceTick = tag.getLong("sinceTick");
        clock.sinceMs = tag.getLong("sinceMs");
        if (tag.contains("completedTick")) clock.completedTick = tag.getLong("completedTick");
        if (tag.contains("completedMs")) clock.completedMs = tag.getLong("completedMs");
        return clock;
    }
}
