package com.yourname.radaraddon.dhground.client;

/**
 * One render frame, not one allowance per tick or per stage. Reserve part of
 * the 1.5 ms for mandatory terrain before the earlier stages spend it. Once
 * ownership is published, its geometry, depth and restore are indivisible.
 * Java cannot interrupt a GL call, an in-flight GC or the scheduler.
 */
final class DhGroundFrameBudget {
    static final long LIMIT = 1_500_000L;
    private long spent, groundEstimate = 1_000_000L;
    private int recovery;
    void reset() { spent = 0; groundEstimate = 1_000_000L; recovery = 0; }
    void begin() { spent = 0; }
    // Optional plan previews do not claim atlas coverage. Avoid flashing
    // them on alternating over/under-budget frames.
    boolean preview(boolean room) {
        if (!room) { recovery = 6; return false; }
        if (recovery > 0) recovery--;
        return recovery == 0;
    }
    long remaining() { return Math.max(0, LIMIT - spent); }
    long uploadAllowance() { return Math.max(0, remaining() - groundEstimate); }
    long askAllowance() { return Math.min(350_000L, uploadAllowance() / 2); }
    void charge(long elapsed) { spent += Math.max(0, elapsed); }
    void ground(long elapsed) {
        charge(elapsed);
        // Always leave some room for forward progress after a slow GL call.
        long sample = Math.max(450_000L, Math.min(1_050_000L, elapsed));
        groundEstimate += (sample - groundEstimate) / 8;
    }
}
