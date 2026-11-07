package com.yourname.radaraddon.observer;

/** Session-local budget for moving the real spectator's vanilla chunk subscription. */
final class ObserverAnchorBudget {
    static final int BURST = 128, REFILL = 16, INTERVAL = 4, MISSING_GRACE = 60, ESTABLISH_GRACE = 20, REACQUIRE_DELAY = 80;
    private static final double FAST_STEP = 3.0, SLOW_STEP = 2.0;
    private long seen, synced, lastFast, establishingUntil, waitingSince = -1;
    private double x, y, z;
    private int credits;
    private boolean paced, beyondBurst;

    boolean paced() { return paced; }
    boolean beyondBurst() { return beyondBurst; }
    boolean waiting(long tick) { return tick < establishingUntil || paced && tick - seen <= MISSING_GRACE; }

    void reset(long tick, double x, double y, double z) {
        seen = synced = lastFast = tick;
        establishingUntil = tick + ESTABLISH_GRACE;
        this.x = x; this.y = y; this.z = z;
        credits = BURST;
        waitingSince = -1;
        paced = beyondBurst = false;
    }

    /** A translated vanilla view has one contiguous run per row/column. Shifting it by dx,dz
     * chunks admits at most (dx+dz) strips, each at most 2r+3 chunks wide in ChunkMap.isChunkInRange.
     * This does not visit intermediate chunks or depend on their loaded/generated state. */
    static long newChunkBound(int view, int fromX, int fromZ, int toX, int toZ) {
        long width = 2L * Math.max(2, Math.min(32, view)) + 3;
        long strips = Math.abs((long) toX - fromX) + Math.abs((long) toZ - fromZ);
        return Math.min(width * width, strips * width);
    }

    boolean move(long tick, double nextX, double nextY, double nextZ, int fromChunkX, int fromChunkZ, int view) {
        long elapsed = Math.max(1, tick - seen);
        double dx=nextX-x, dy=nextY-y, dz=nextZ-z;
        double stepSquared = (dx*dx + dy*dy + dz*dz) / ((double)elapsed * elapsed);
        seen = tick;
        x = nextX; y = nextY; z = nextZ;
        if (stepSquared >= FAST_STEP*FAST_STEP) paced = true;
        if (stepSquared >= SLOW_STEP*SLOW_STEP) lastFast = tick;
        if (!paced) {
            credits = BURST;
            synced = tick;
            return true;
        }
        long cost = newChunkBound(view, fromChunkX, fromChunkZ,
                (int)Math.floor(nextX/16), (int)Math.floor(nextZ/16));
        beyondBurst = cost > BURST;
        int width = 2*Math.max(2, Math.min(32, view))+3;
        credits = (int) Math.min(beyondBurst ? width*width : BURST, credits + Math.min(width*width,elapsed)*REFILL);
        if (beyondBurst) {
            // Accumulate only while waiting. Once funded, reacquire the ONE current destination,
            // never the intervening path. The vanilla send is one view transition, not a byte rate limit.
            if (waitingSince < 0) waitingSince = tick;
            if (tick - waitingSince < REACQUIRE_DELAY || credits < cost) return false;
        }
        if (cost > credits || tick - synced < INTERVAL) return false;
        credits -= (int) cost;
        beyondBurst = false;
        waitingSince = -1;
        synced = tick;
        // Slowing down cannot bypass the cap and jump straight to a distant, unloaded view.
        if (tick - lastFast >= 10) paced = false;
        return true;
    }
}
