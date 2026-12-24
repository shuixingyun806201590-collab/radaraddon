package com.yourname.radaraddon.beampd;

/**
 * LZ-1 small beam point-defence turret numbers and rules, no Minecraft types (javac tests run them as-is).
 * <p>
 * Kill model = the CIWS's (CiwsBlockEntity.fireRound): a munition dies after NEED_* "hits" stored on it; the CIWS lands
 * 0.88..0.18 hits per firing tick inside 180 blocks (pk falls with range). The beam lands a steady dose instead,
 * {@link #DOSE_NEAR} at the muzzle falling to {@link #DOSE_FAR} at {@link #RANGE}, times the weather factor (clear 1,
 * rain 0.5, thunderstorm 0.25: user 11-05). At ~90 blocks that is 0.56 vs the CIWS's 0.57: "a little below the CIWS",
 * with three times the reach. Power only: FE, no ammunition.
 */
public final class BeamPdTuning {
    private BeamPdTuning() {}

    /** Engagement range (blocks), user 11-05 "about 600". */
    public static final double RANGE = 600;
    /** Weather factors for this weapon (BeamWeatherMath shared rule, own numbers; the light lance keeps 0.75 / 0.5). */
    public static final double RAIN = 0.5, THUNDER = 0.25;
    /** Dose per lasing tick at the muzzle and at RANGE, in CIWS "hits". */
    public static final double DOSE_NEAR = 0.6, DOSE_FAR = 0.36;
    /** Hits to kill, as CombatRangeConfig.CIWS_HITS_MISSILE / _SHELL / _BOMB. */
    public static final int NEED_MISSILE = 16, NEED_SHELL = 8, NEED_BOMB = 28;

    /** Forge Energy: buffer, intake per tick (any face), draw while lasing, draw while open and tracking. */
    public static final int FE_CAPACITY = 120_000, FE_RECEIVE = 2_000, FE_FIRE = 300, FE_READY = 10;

    /** Art clips: deploy 0.7 s (doors open), stow 1 s (doors close); glow on in 0.2 s. */
    public static final int DEPLOY_TICKS = 14, STOW_TICKS = 20, GLOW_TICKS = 4;
    /** Doors stay open this long with no target before stowing. */
    public static final int HOLD_OPEN_TICKS = 40;
    /** Threat search cadence (as the ECS threat scan / SeaRAM), mob search cadence and radius (performance cap). */
    public static final int SEARCH_TICKS = 5, MOB_SEARCH_TICKS = 20;
    public static final double MOB_RANGE = 128;
    /** Candidates looked at per search (nearest first, as the CIWS's 24) and line-of-sight casts per search. */
    public static final int MAX_CANDIDATES = 24, LOS_TRIES = 4;
    /** Line of sight re-cast every this many ticks while lasing; this many blocked ticks drop the target. */
    public static final int LOS_RECHECK = 4, LOS_LOST_TICKS = 10;
    /** Mobs: every MOB_HIT_EVERY lasing ticks set on fire for MOB_FIRE_SECONDS and hurt MOB_DAMAGE x weather. */
    public static final int MOB_HIT_EVERY = 10, MOB_FIRE_SECONDS = 5;
    public static final float MOB_DAMAGE = 2.0f;
    /** Slew (degrees per tick), alignment needed to lase, pitch limits. */
    public static final float YAW_RATE = 10f, PITCH_RATE = 8f, AIM_TOL = 3f, PITCH_MIN = -10f, PITCH_MAX = 75f;
    /** A redstone pulse lases the nearest threat for up to this many ticks. */
    public static final int REDSTONE_BURST = 60;
    /** FE per kill used for the ECS "rounds" figure (a missile at 300 blocks in clear weather). */
    public static final int FE_PER_KILL_ESTIMATE = FE_FIRE * 34;

    /** Phase codes (sync / menu, append only). */
    public static final int P_STOWED = 0, P_OPENING = 1, P_READY = 2, P_LASING = 3, P_CLOSING = 4;

    /** Dose per lasing tick at a distance, with the weather factor; 0 outside the range. */
    public static double dose(double dist, double weather) {
        if (!(dist >= 0) || dist > RANGE) return 0;
        return (DOSE_NEAR + (DOSE_FAR - DOSE_NEAR) * dist / RANGE) * Math.max(0, weather);
    }

    /** Lasing ticks to kill a munition that needs {@code need} hits (Integer.MAX_VALUE when it cannot). */
    public static boolean shellWindow(double d2,double dot,double speed2) {
        return d2<=120*120 && dot>0 && speed2>.0001 && dot<=14*speed2
                && d2*speed2-dot*dot<=22*22*speed2;
    }

    public static double aiDose(double dist, double weather, int need) {
        double scale = need == NEED_SHELL ? 5 : need == NEED_BOMB ? 40 : 0.06;
        return dose(dist, weather) * scale;
    }

    public static int ticksToKill(double dist, double weather, int need) {
        double d = dose(dist, weather);
        return d <= 0 ? Integer.MAX_VALUE : (int) Math.ceil(need / d - 1e-9);
    }

    public static boolean canLase(int energy) {
        return energy >= FE_FIRE;
    }

    /** FE drawn this tick in a phase. */
    public static int draw(int phase) {
        return phase == P_LASING ? FE_FIRE : phase == P_READY || phase == P_OPENING ? FE_READY : 0;
    }

    /** Yaw step toward a target (wraps), at most rate. */
    public static float slewYaw(float cur, float target, float rate) {
        float d = wrap(target - cur);
        return wrap(cur + Math.max(-rate, Math.min(rate, d)));
    }

    public static float slewPitch(float cur, float target, float rate) {
        float t = Math.max(PITCH_MIN, Math.min(PITCH_MAX, target));
        return cur + Math.max(-rate, Math.min(rate, t - cur));
    }

    public static boolean aligned(float yaw, float pitch, float wantYaw, float wantPitch) {
        float wp = Math.max(PITCH_MIN, Math.min(PITCH_MAX, wantPitch));
        return Math.abs(wrap(wantYaw - yaw)) <= AIM_TOL && Math.abs(wp - pitch) <= AIM_TOL && Math.abs(wantPitch - wp) <= AIM_TOL;
    }

    public static float wrap(float deg) {
        float d = deg % 360f;
        if (d >= 180f) d -= 360f;
        if (d < -180f) d += 360f;
        return d;
    }

    /**
     * Next phase. {@code want} = a target is held and FE allows; {@code sinceChange} = ticks in the current phase;
     * {@code lase} = aligned with line of sight this tick.
     */
    public static int next(int phase, boolean want, boolean lase, int sinceChange, int idleTicks) {
        return switch (phase) {
            case P_STOWED -> want ? P_OPENING : P_STOWED;
            case P_OPENING -> sinceChange >= DEPLOY_TICKS ? (want && lase ? P_LASING : P_READY) : P_OPENING;
            case P_READY, P_LASING -> want ? (lase ? P_LASING : P_READY) : idleTicks >= HOLD_OPEN_TICKS ? P_CLOSING : P_READY;
            case P_CLOSING -> want ? P_OPENING : sinceChange >= STOW_TICKS ? P_STOWED : P_CLOSING;
            default -> P_STOWED;
        };
    }

    /** Rounds-equivalent the ECS weapon panel shows (FE / FE_PER_KILL_ESTIMATE, at most 99). */
    public static int roundsFor(int energy) {
        return Math.max(0, Math.min(99, energy / FE_PER_KILL_ESTIMATE));
    }
}
