package com.yourname.radaraddon.dhground;

/** Two bounded edit observations; the later sample is a retry window, not a global lighting completion barrier. */
final class DhGroundObjectEdit {
    long readyAt;
    final long confirmAt;
    boolean confirming;
    DhGroundObjectEdit(long tick) { readyAt = tick + 2; confirmAt = tick + 20; }
}
