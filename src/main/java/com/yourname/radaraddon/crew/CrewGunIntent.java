package com.yourname.radaraddon.crew;

/**
 * CREW-P3 (card 3.1): what the player at the gun sight wants this tick - sight open, the world-frame line of sight (deg, MC
 * convention: yaw = atan2(-x, z), pitch positive down as the player's view), and two counters that change once per press
 * (fire, ammo kind) so a lost or repeated packet neither drops nor repeats a shot. {@code seq} orders packets. Top-level.
 */
public record CrewGunIntent(boolean view, double yawDeg, double pitchDeg, int fireSeq, int ammoSeq, int seq) {
    public static final CrewGunIntent NONE = new CrewGunIntent(false, 0, 0, 0, 0, Integer.MIN_VALUE);

    /** Finite angles, pitch within [-90, 90]. */
    public boolean valid() {
        return Double.isFinite(yawDeg) && Double.isFinite(pitchDeg) && pitchDeg >= -90 && pitchDeg <= 90;
    }
}
