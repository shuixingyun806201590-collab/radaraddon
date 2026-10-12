package com.yourname.radaraddon.munition.terrain;

/** Radius is the addRegionTicket radius, not a promise that every covered chunk entity-ticks. */
public enum LeasePurpose {
    COLLISION(2, true),
    PREPARATION(2, true),
    EVENT(2, true),
    REPRESENTATION(2, true),
    OBSERVATION(2, true);

    public final int radius;
    public final boolean forceTicks;

    int priority() { return this == EVENT ? 0 : this == COLLISION ? 1 : 2; }

    LeasePurpose(int radius, boolean forceTicks) {
        this.radius = radius;
        this.forceTicks = forceTicks;
    }
}
