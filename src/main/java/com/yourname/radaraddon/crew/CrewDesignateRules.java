package com.yourname.radaraddon.crew;

/**
 * CREW-DES-1 (user 11-24, GHPC-style commander designation; card docs/ai/tasks/2026-11-24-crew-cmd-designate.md): the commander
 * points the gun at what he looks at; the gunner's input cancels it, the gun on the point ends it. Pure (no Minecraft types).
 * Top-level.
 */
public final class CrewDesignateRules {
    private CrewDesignateRules() {}

    /** Refusal reasons (0 = accepted); index of {@code crew.radaraddon.designate_refused.N}. */
    public static final int OK = 0, R_NOT_COMMANDER = 1, R_NO_GUN = 2, R_TAOV = 3, R_HAND = 4, R_NOT_OURS = 5, R_RATE = 6, R_NO_GUNNER = 7;
    /** The gunner's line moving this far from where it was when the designation began cancels it (deg). */
    public static final double CANCEL_DEG = 1.5;
    /** On the point within this (deg) for {@link #DONE_TICKS} ticks in a row ends it. */
    public static final double DONE_DEG = 0.3;
    public static final int DONE_TICKS = 10;
    /** A designation lasts at most this long (ticks). */
    public static final long TIMEOUT = 200;
    /** Designate packets one player may send per tick. */
    public static final int MAX_PER_TICK = 2;

    /**
     * Whether a designation from a player in a seat of {@code role} (CrewSeatAssign ROLE_*) is taken: a commander's seat; a gun
     * present; not held by TAOV or a player's own hands (or a campaign unit); {@code state} as {@link #state} with him designating
     * (GUN / IDLE / {@link #CMD_HELD}; user 11-24: an empty gunner's seat is taken by the commander); at most
     * {@link #MAX_PER_TICK} this tick ({@code sentThisTick} counts this one).
     */
    public static int validate(int role, boolean gunPresent, int owner, int state, int sentThisTick) {
        if (role != CrewSeatAssign.ROLE_COMMANDER) return R_NOT_COMMANDER;
        if (sentThisTick > MAX_PER_TICK) return R_RATE;
        if (!gunPresent || state == CrewGunRules.NO_GUN) return R_NO_GUN;
        if (owner == CrewGunRules.OWNER_TAOV || state == CrewGunRules.TAOV_OWNED) return R_TAOV;
        if (owner == CrewGunRules.OWNER_HAND || state == CrewGunRules.HAND_OWNED) return R_HAND;
        if (!holds(state) && state != CrewGunRules.NO_GUNNER) return R_NOT_OURS;   // user 11-24: an empty gunner's seat - the commander takes it
        return OK;
    }

    /**
     * User 11-24 (CREW: "炮手座空着时，车长可以直接接管"): the gun session's state with the commander designating - he counts as a
     * player at the gun ({@code playerGunner}: an AI-held gun is taken as a player gunner takes it); with nobody in the gunner's
     * seat the commander holds it himself ({@link #CMD_HELD}). Without a designation it is {@link CrewGunRules#decide} unchanged.
     */
    public static int state(boolean gunPresent, int owner, boolean gunnerAlive, boolean controllerPresent, boolean playerGunner, boolean designating) {
        int st = CrewGunRules.decide(gunPresent, owner, gunnerAlive, controllerPresent, playerGunner || designating);
        return designating && st == CrewGunRules.NO_GUNNER ? CMD_HELD : st;
    }

    /** The commander holds the gun (gunner's seat empty, designating) - a state beside CrewGunRules' 0..7. */
    public static final int CMD_HELD = 8;

    /** The crew holds the mount: GUN / IDLE, or the commander's own hold. */
    public static boolean holds(int state) {
        return CrewGunRules.holdsMount(state) || state == CMD_HELD;
    }

    /** A gunner sat down while the commander held the gun: control goes to him straight away (no release in between). */
    public static boolean gunnerTookOver(int prev, int now) {
        return prev == CMD_HELD && now != CMD_HELD && CrewGunRules.holdsMount(now);
    }

    /** The point {@code p} held within {@code max} blocks of {@code from} along the same line; null for bad input. */
    public static double[] clampRange(double[] from, double[] p, double max) {
        if (from == null || p == null || from.length < 3 || p.length < 3) return null;
        for (int i = 0; i < 3; i++) if (!Double.isFinite(from[i]) || !Double.isFinite(p[i])) return null;
        double dx = p[0] - from[0], dy = p[1] - from[1], dz = p[2] - from[2], d = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (!(max > 0) || d <= max) return p.clone();
        double k = max / d;
        return new double[]{from[0] + dx * k, from[1] + dy * k, from[2] + dz * k};
    }

    /**
     * The gunner takes the gun back: his line (mouse, or the wanted line by hand - manual traverse moves it) moved more than
     * {@link #CANCEL_DEG} since the designation began.
     */
    public static boolean gunnerCancels(double[] startDir, double[] nowDir) {
        if (startDir == null || nowDir == null) return false;
        return CrewSightRules.angleDeg(startDir, nowDir) > CANCEL_DEG;
    }

    /**
     * The ticks in a row the gun has been on the point, after this tick's error {@code errDeg}: on (&lt;= {@link #DONE_DEG}) adds
     * one; off, unknown, or the elevation held by an autoloader's loading window ({@code pitchHeld}: only the traverse follows
     * the point then, the elevation comes after the window) starts again at 0.
     */
    public static int onPoint(int held, double errDeg, boolean pitchHeld) {
        if (pitchHeld || !(errDeg <= DONE_DEG)) return 0;
        return Math.max(0, held) + 1;
    }

    public static boolean done(int held) {
        return held >= DONE_TICKS;
    }

    /**
     * User 11-24 ("车长可以长按右键呼出瞄准圈，让炮塔指向瞄准圈处"): the commander holds the override - his packets come every
     * {@link #OVERRIDE_EVERY} ticks; one from the same commander within {@link #REFRESH_TICKS} of the last only moves the point
     * (no new start: no log, no message, the timeout runs from it).
     */
    public static boolean refresh(boolean sameCommander, long sinceLastTicks) {
        return sameCommander && sinceLastTicks >= 0 && sinceLastTicks <= REFRESH_TICKS;
    }

    public static final int OVERRIDE_EVERY = 2;
    public static final long REFRESH_TICKS = 5;

    public static boolean timedOut(long since, long now) {
        return now - since > TIMEOUT;
    }
}
