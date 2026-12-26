package com.yourname.radaraddon.limb;

/**
 * Overwrite for each server tick. The caller selects a legal hostile for the current
 * team and rechecks it before acting. All distances are world blocks, health and
 * weather are fractions. No level, entity or ship references survive a decision.
 */
public final class StalkerSense {
    public long now;
    public int targetId = -1, team, lostLegs;
    public boolean visible, player, heavy, frontFire, covered, isolated, tailLost;
    /** A visible, eligible person marked by the spotter or shaken by the landing. */
    public boolean priority;
    /** Only the TAOV S50 can reach into a formation. A generic test rig still waits for an isolated target. */
    public boolean s50, infantry, supporting;
    /** busy includes an in-flight strike. missed is the one-tick negative acknowledgement. */
    public boolean busy, missed, depression, diving, stomping;
    /** Horizontal distance from the hull centre. range remains the 3-D reach test from the tail. */
    public double combatRange = Double.POSITIVE_INFINITY;
    public double health = 1, range = Double.POSITIVE_INFINITY, reach, rain, storm, nukeHaze;
}
