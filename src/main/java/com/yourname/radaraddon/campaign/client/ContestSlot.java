package com.yourname.radaraddon.campaign.client;

/** One enemy spawn slot in the contest panel (top-level: render-path data). Times in seconds of Util.getMillis(). */
final class ContestSlot {
    static final int EMPTY = -1, JET = 0, HELI = 1, BOMBER = 2;
    int kind;
    /** Cooldown of an empty slot: from cd0 to cd1. */
    double cd0, cd1;
    /** When the slot was added (slides in) and last filled (icon pops); very negative = long ago. */
    double added = -99, filled = -99;

    ContestSlot(int kind, double now, double cooldownS) {
        this.kind = kind;
        this.cd0 = now;
        this.cd1 = kind == EMPTY ? now + cooldownS : now;
        if (kind != EMPTY) filled = now;
    }
}
