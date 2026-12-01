package com.yourname.radaraddon.turret;

/** Pure occupancy policy; a short grace covers seat transfers and world/entity loading. */
public final class TurretCrewRules {
    private TurretCrewRules() {}
    public static final int NONE = 0, ASSEMBLE = 1, STOW = 2, CANCEL_STOW = 3;
    public static final int EMPTY_GRACE = 20, LOAD_GRACE = 40;

    public static int action(boolean managed, boolean known, boolean occupied, boolean active, boolean stowing, long emptyTicks) {
        if (!managed || !known) return NONE;
        if (occupied) return !active ? ASSEMBLE : stowing ? CANCEL_STOW : NONE;
        return active && !stowing && emptyTicks >= EMPTY_GRACE ? STOW : NONE;
    }
}
