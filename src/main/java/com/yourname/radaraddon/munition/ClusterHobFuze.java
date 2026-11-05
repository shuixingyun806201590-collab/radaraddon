package com.yourname.radaraddon.munition;

/**
 * CLU-1 cluster canister height-of-burst fuze (user 11-05: "集束炸弹没法调散落高度，导致子炸弹散落范围有限"; "玩家能在投弹镜里面调就行").
 * One rule for ClusterSubOps.tickAirburst (the game) and the NB-1 bombsight / CCIP solve:
 * <ul>
 * <li>hob <= 0 (no setting: every canister not dropped by a bombsight set to a height, old saves): the legacy timer, open
 * after {@link #TIMER_TICKS} entity ticks.</li>
 * <li>hob > 0: armed after {@link #ARM_TICKS} entity ticks (clear of the aircraft), then open on the first tick the canister
 * is at most hob blocks above the ground under it (world heightmap, loaded chunks only). Ground unknown: the timer.</li>
 * <li>A canister opened by the HOB fuze throws its bomblets outward at up to {@link #EJECT} blocks/tick (direction = their
 * offset in the pattern; the middle one gets none), so the pattern on the ground grows with the time they fall, i.e. with
 * the burst height. Horizontal damping ({@link ClusterBombletKinematics#DAMP}) caps the extra reach at EJECT / (1 - DAMP).</li>
 * </ul>
 * Pure; top-level class.
 */
public final class ClusterHobFuze {
    public static final int TIMER_TICKS = 30;
    public static final int ARM_TICKS = 20;
    /** Bombsight settings (blocks above ground), cycled with H; index 0 = the timer. */
    public static final int[] LEVELS = {0, 50, 100, 200, 400};
    public static final double EJECT = 0.35;

    private ClusterHobFuze() {}

    /** Does a canister of this age (entity ticks, counted after its move), at height y over ground groundY (NaN: unknown), open? */
    public static boolean opens(int age, double y, double groundY, int hob) {
        if (hob <= 0) return age >= TIMER_TICKS;
        if (age < ARM_TICKS) return false;
        if (Double.isNaN(groundY)) return age >= TIMER_TICKS;
        return y - groundY <= hob;
    }

    /** Outward speed (blocks/tick) a canister opened with this hob gives its bomblets: EJECT, or none for the timer. */
    public static double eject(int hob) {
        return hob > 0 ? EJECT : 0;
    }

    /** How far a bomblet thrown at EJECT ends up from the middle one after falling this many ticks (blocks). */
    public static double ejectReach(int hob, double ticks) {
        double d = ClusterBombletKinematics.DAMP;
        return eject(hob) * (1 - Math.pow(d, Math.max(0, ticks))) / (1 - d);
    }

    /** Upper bound of {@link #ejectReach}: the damping's limit. */
    public static double maxEjectReach() {
        return EJECT / (1 - ClusterBombletKinematics.DAMP);
    }

    /** Setting index clamped, and its height. */
    public static int level(int index) {
        return LEVELS[Math.max(0, Math.min(LEVELS.length - 1, index))];
    }
}
