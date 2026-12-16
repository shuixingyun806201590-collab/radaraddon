package com.yourname.radaraddon.client.perf;

/** One Embeddium update. Stop before dequeue, never after taking ownership of a section. */
public final class MeshBudget {
    private static final boolean OFF = Boolean.getBoolean("radaraddon.disableMeshBudget");
    private long started, limit;
    private int urgent, normal, initial, urgentLimit, laneLimit, floor;
    private boolean enabled;
    private int ships;
    private static final boolean SHIP_OFF = Boolean.getBoolean("radaraddon.disableShipBurstBudget");

    public void begin(long now, boolean immediate, boolean stressed) {
        begin(now, immediate, stressed, 0);
    }

    public void begin(long now, boolean immediate, boolean stressed, int terrain) {
        enabled = !OFF && !immediate;
        started = now;
        limit = stressed ? 1_500_000L : 3_000_000L;
        urgentLimit = stressed ? 4 : 8;
        // Count actual work even when queue submission is cheap. Reserve
        // independent progress for updates and first visibility under continuous load.
        floor = terrain == 2 ? 1 : 2;
        laneLimit = terrain == 2 ? 2 : terrain == 1 ? 4 : Integer.MAX_VALUE;
        if (terrain != 0) {
            urgentLimit = Math.min(urgentLimit, terrain == 2 ? 2 : 4);
            limit = Math.min(limit, terrain == 2 ? 800_000L : 1_500_000L);
        }
        urgent = normal = initial = ships = 0;
    }

    public boolean defer(boolean important, boolean first, long now) {
        if (!enabled) return false;
        long elapsed = now - started;
        // Count actual mesh preparations, not obsolete entries removed from the queue.
        if (important) return urgent >= urgentLimit || (urgent >= 2 && elapsed >= limit);
        int count = first ? initial : normal;
        return count >= laneLimit || (count >= floor && elapsed >= limit);
    }

    // The next queue head may belong to terrain. Always leave progress in
    // every lane and never apply to sorting or an immediate rebuild.
    public void shipPrepared() {
        if (!enabled || SHIP_OFF || ++ships < 2) return;
        laneLimit = Math.min(laneLimit, 4);
        urgentLimit = Math.min(urgentLimit, 3);
        limit = Math.min(limit, 1_250_000L);
    }

    public void prepared(boolean important, boolean first) {
        if (important) urgent++;
        else if (first) initial++;
        else normal++;
    }
}
