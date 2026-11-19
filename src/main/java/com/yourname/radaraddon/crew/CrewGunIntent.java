package com.yourname.radaraddon.crew;

/**
 * CREW-P3 (card 3.1): what the player at the gun sight wants this tick - sight open, the world-frame line of sight (deg, MC
 * convention: yaw = atan2(-x, z), pitch positive down as the player's view), and two counters that change once per press
 * (fire, ammo kind) so a lost or repeated packet neither drops nor repeats a shot. {@code seq} orders packets. CREW-P3S:
 * {@code manual} = the line of sight is traversed by hand (WASD) - the gun lays for the zero range along it, not for the
 * range under the cross (card 3.1, review M4'). Top-level.
 */
public record CrewGunIntent(boolean view, double yawDeg, double pitchDeg, int fireSeq, int ammoSeq, int seq, boolean manual,
                            boolean lase, boolean dump, boolean lastReturn, boolean third) {
    public static final CrewGunIntent NONE = new CrewGunIntent(false, 0, 0, 0, 0, Integer.MIN_VALUE);

    /**
     * P3S's shape. SCOPE-M1 (card 3.3, protocol 4): {@code lase} / {@code dump} = this packet carries a press of the M1 sight's
     * rangefinder / lead-dump key (latched by the server until its next tick at the sight), {@code lastReturn} = the
     * rangefinder takes the last return (state, not a press).
     */
    public CrewGunIntent(boolean view, double yawDeg, double pitchDeg, int fireSeq, int ammoSeq, int seq, boolean manual) {
        this(view, yawDeg, pitchDeg, fireSeq, ammoSeq, seq, manual, false, false, false);
    }

    /**
     * SCOPE-M1's shape. User 11-19 ("第三人称也支持开炮", protocol 5): {@code third} = the gunner lays from a third-person view,
     * the sight closed - the line runs from the sight point to what is under the screen centre, and the gun lays for the range
     * along it (the M1 sight's stored range does not apply).
     */
    public CrewGunIntent(boolean view, double yawDeg, double pitchDeg, int fireSeq, int ammoSeq, int seq, boolean manual,
                         boolean lase, boolean dump, boolean lastReturn) {
        this(view, yawDeg, pitchDeg, fireSeq, ammoSeq, seq, manual, lase, dump, lastReturn, false);
    }

    /** Mouse aim (P3). */
    public CrewGunIntent(boolean view, double yawDeg, double pitchDeg, int fireSeq, int ammoSeq, int seq) {
        this(view, yawDeg, pitchDeg, fireSeq, ammoSeq, seq, false);
    }

    /** Finite angles, pitch within [-90, 90]. */
    public boolean valid() {
        return Double.isFinite(yawDeg) && Double.isFinite(pitchDeg) && pitchDeg >= -90 && pitchDeg <= 90;
    }
}
