package com.yourname.radaraddon.campaign;

import com.yourname.radaraddon.campaign.front.FrontApproach;

/** A virtual approach belongs to the slot, not to a particular pad or an observer.
 * Only advances on the front's own clock while observed. Terrain is never ticketed. */
final class FrontTankMarch {
    private static final int REAR = FrontApproach.REAR;
    private static final int STEP = 4; // 5 blocks per second
    private static final int LIMIT = (REAR + 40) * STEP;
    private int ticks;
    private long last = -1;

    void update(long now) {
        if (last >= 0 && now > last) ticks += (int)Math.min(LIMIT - ticks, now - last);
        last = now;
    }

    void pause() { last = -1; }
    int elapsed() { return ticks; }
    void restore(int saved) {
        ticks = Math.min(LIMIT, Math.max(0, saved));
        pause();
    }

    int remaining() { return Math.max(0, REAR - ticks / STEP); }

    // For a short simulation distance the old fixed +32 m ring can be
    // entirely outside ticking chunks. Scan different depths as well as
    // columns, preferring the rear. A column that has already passed the
    // lip virtually may enter on its own side of no man's land.
    int offset(int attempt) {
        int distance = REAR - ticks / STEP;
        if (distance >= 16) return distance;
        int lane = Math.floorMod(attempt, 13);
        if (distance <= -16 && (lane & 1) == 1) return distance;
        return 0; // Walk complete. Let the pad adapt to the local trench spacing.
    }

    static boolean canDeploy(boolean oppositeReady, long heldSince, long now) {
        // Give the other side two seconds to find a matching pad. Do not
        // starve an entire front if only one side has a safe arrival.
        return oppositeReady || now - heldSince >= 40;
    }
}
