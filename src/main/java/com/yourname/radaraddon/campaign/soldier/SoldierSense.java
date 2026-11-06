package com.yourname.radaraddon.campaign.soldier;

/**
 * PL-016 S8: what the soldier's brain reads each tick (the goal refreshes the expensive parts - targets, cover - on its own
 * cadence and carries them over between looks). Pure data, top-level.
 */
public final class SoldierSense {
    /** A target the kind may shoot is in sight (SoldierTargets.pick found one at the last look). */
    public boolean target;
    public double targetDist;
    /** The shoulder SAM's seeker holds the chosen aircraft this tick (IR capture matches the target). */
    public boolean locked;
    /** A point to go to (the director's target sector, spread per squad member); and whether we are there. */
    public boolean goal, atGoal;
    /** Standing behind something solid toward the threat; a better spot was found nearby. */
    public boolean inCover, coverNear;
    /** Hit within the last 2 s. */
    public boolean hurt;
    /** A campaign tank close by with this soldier in or near its way (SoldierYield). */
    public boolean yieldTank;
    /** A friendly soldier or campaign hull sits on the line of fire: hold the trigger. */
    public boolean friendlyInLine;
    /** The navigation is still following a path. */
    public boolean moving;
}
