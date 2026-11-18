package com.yourname.radaraddon.crew;

/**
 * SCOPE-M1: one lase ({@link CrewLaser#evaluate}): {@code status} OK / INVALID / FAR, the range read (m, rounded), more than one
 * return, how many returns. Pure. Top-level (packet field source).
 */
public record CrewLaseResult(int status, int range, boolean multi, int returns) {
    public boolean ok() {
        return status == CrewLaser.OK;
    }
}
