package com.yourname.radaraddon.client.perf;

/** One Embeddium update. Stop before dequeue, never after taking ownership of a section. */
public final class MeshBudget {
    private static final boolean OFF = Boolean.getBoolean("radaraddon.disableMeshBudget");
    private long started, limit;
    private int urgent, normal, initial, urgentLimit;
    private boolean enabled;

    public void begin(long now, boolean immediate, boolean stressed) {
        enabled = !OFF && !immediate;
        started = now;
        limit = stressed ? 1_500_000L : 3_000_000L;
        urgentLimit = stressed ? 4 : 8;
        urgent = normal = initial = 0;
    }

    public boolean defer(boolean important, boolean first, long now) {
        if (!enabled) return false;
        long elapsed = now - started;
        // Count actual mesh preparations, not obsolete entries removed from the queue.
        if (important) return urgent >= urgentLimit || (urgent >= 2 && elapsed >= limit);
        return (first ? initial : normal) >= 2 && elapsed >= limit;
    }

    public void prepared(boolean important, boolean first) {
        if (important) urgent++;
        else if (first) initial++;
        else normal++;
    }
}
