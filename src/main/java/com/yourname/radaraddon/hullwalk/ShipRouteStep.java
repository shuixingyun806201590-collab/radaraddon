package com.yourname.radaraddon.hullwalk;

/**
 * PA-1: one cell of a ship route (ship-local), with the move that enters it and whether a door / trapdoor in the body's cells
 * must be opened before entering. Pure, top-level (it lives in per-tick boarding state).
 */
public final class ShipRouteStep {
    public final int x, y, z;
    /** {@link ShipRoute#WALK} / STEP_UP / STEP_DOWN / CLIMB_UP / CLIMB_DOWN; the first step is WALK (the start). */
    public final int action;
    public final boolean opens;

    public ShipRouteStep(int x, int y, int z, int action, boolean opens) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.action = action;
        this.opens = opens;
    }

    public boolean at(int[] c) {
        return c != null && c.length >= 3 && c[0] == x && c[1] == y && c[2] == z;
    }

    @Override
    public String toString() {
        return "(" + x + "," + y + "," + z + ")" + ShipRoute.actionName(action) + (opens ? "+open" : "");
    }
}
