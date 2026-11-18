package com.yourname.radaraddon.para;

/**
 * PA-3 card 3.7 (the paratrooper's jump animation), pure: no client classes, so the server reads the durations too.
 * <ul>
 * <li>Set by the server (ParaJumpAct): STAND_UP, HOOK_UP, IN_DOOR, LAND_ROLL, GATHER, CLIMB. The server keeps a lander
 * where he is for {@link #LAND_ROLL_TICKS}, then sets GATHER; after {@link #GATHER_TICKS} it clears it to NONE and he
 * trots to the rally point.</li>
 * <li>Worked out on the client, not synced ({@link #which}): EXIT ({@link #EXIT_TICKS} after he leaves the carrier in the
 * air), FREEFALL, CANOPY (riding the canopy; its opening shock sways him for {@link #CANOPY_SWAY_TICKS}).</li>
 * </ul>
 * A pose is a {@code float[N]} ({@link #target}): the humanoid joints (radians), then the whole body (lean, roll, drop,
 * pivot); NaN - left to the model and its renderer (the vanilla / carrier animation, PC-7's canopy pose, the seat's drop). Each pose starts where the one
 * before it in a jump ends and no joint moves more than {@link #MAX_STEP} a tick; the client follows the target at most
 * that fast ({@link #step}), which is the blend: a gap of up to {@code BLEND_TICKS * MAX_STEP} closes within
 * {@link #BLEND_TICKS}, and handing a joint back to the model goes the same way. Top-level.
 */
public final class ParaJumpPoses {
    private ParaJumpPoses() {}

    /** Up from the seat: knees and hips from bent to straight; then the carrier's own walk / climb takes over (all joints). */
    public static final int STAND_UP_TICKS = 10;
    /** Right hand up to the static line and the hook clipped on; then held there. The legs stay the carrier's walk. */
    public static final int HOOK_UP_TICKS = 15;
    /** Out of the door: arms forward and back in, leaning out up to 35 degrees and back. */
    public static final int EXIT_TICKS = 6;
    /** The parachute landing fall: feet, calf, thigh, back to the ground, one roll over. The server holds him still this long. */
    public static final int LAND_ROLL_TICKS = 16;
    /** Kneeling, pulling the canopy in hand over hand. The server holds him still this long, then clears it to NONE. */
    public static final int GATHER_TICKS = 40;
    /** The canopy's opening shock: a sway of 12 degrees dying out over this long from the canopy's first tick. */
    public static final int CANOPY_SWAY_TICKS = 30;
    /** Between two worked-out states (EXIT / FREEFALL / CANOPY) the angles blend over this long. */
    public static final int BLEND_TICKS = 3;

    // ---- added with the angles (11-18); the seven above are the ones agreed with CREW and keep their values ----

    /** From the hook-up hold to the door stance (ParaJumpAct.DOOR_MIN_TICKS keeps him there at least as long). */
    public static final int IN_DOOR_TICKS = 6;
    /** Down onto the knees at the start of GATHER, and up again at its end. */
    public static final int KNEEL_TICKS = 8;
    /** The most a joint (radians) or the lean / roll moves in a tick; card 3.7: at most 0.35. */
    public static final float MAX_STEP = 0.35F;
    /** The most the body drops or rises in a tick (blocks): PC-6's roll squeezed into LAND_ROLL_TICKS goes 0.11. */
    public static final float MAX_DROP_STEP = 0.15F;
    /** Handing a joint back to the model: once this close, the model's own value is shown. */
    public static final float RELEASE = 0.05F;

    /** Poses: the synced ones carry ParaJumpAct's numbers (the client maps them, ParatrooperPoses); then the worked-out ones. */
    public static final int NONE = 0, STAND_UP = 1, HOOK_UP = 2, IN_DOOR = 3, LAND_ROLL = 4, GATHER = 5, CLIMB = 6,
            EXIT = 7, FREEFALL = 8, CANOPY = 9;

    /** Joint slots: right / left arm, right / left leg (x, y, z), head pitch. */
    public static final int RA_X = 0, RA_Y = 1, RA_Z = 2, LA_X = 3, LA_Y = 4, LA_Z = 5, RL_X = 6, RL_Y = 7, RL_Z = 8,
            LL_X = 9, LL_Y = 10, LL_Z = 11, HEAD_X = 12, JOINTS = 13;
    /**
     * Whole-body slots: lean forward (rad, about the feet), roll over onto the right side (rad, about {@link #PIVOT}),
     * drop (blocks down), the roll's pivot (blocks over the feet).
     */
    public static final int LEAN = 13, ROLL = 14, DROP = 15, PIVOT = 16, N = 17;

    /**
     * Vanilla's riding pose (HumanoidModel.setupAnim, riding) and the seat's drop (ParatrooperRenderer.SEATED_DROP): STAND_UP
     * starts from them, on the carrier at standing height, so the drop comes off as he gets up.
     */
    static final float SIT_ARM_X = (float) (-Math.PI / 5.0), SIT_LEG_X = -1.4137167F, SIT_LEG_Y = (float) (Math.PI / 10.0),
            SIT_LEG_Z = 0.07853982F, SIT_DROP = 0.85F;
    /** Hooked up: right hand up on the static line, left on the harness at the chest, looking up a little. */
    static final float HOOK_RA_X = -2.6F, HOOK_RA_Z = -0.15F, HOOK_LA_X = -0.6F, HOOK_LA_Z = 0.35F, HOOK_HEAD_X = -0.15F;
    /** In the door: both hands forward and out on its edges, knees bent, looking out, leaning out 20 degrees. */
    static final float DOOR_ARM_X = -1.35F, DOOR_ARM_OUT = 0.55F, DOOR_LEG_X = -0.25F, DOOR_HEAD_X = -0.1F,
            DOOR_LEAN = (float) Math.toRadians(20.0), DOOR_DROP = 0.1F;
    /** Out of the door the lean peaks at this, this many ticks in, then comes back to upright. */
    static final float EXIT_LEAN = (float) Math.toRadians(35.0), EXIT_PEAK = 2.0F;
    /**
     * The count (PC-6, client.ParachutePose COUNT_*: the same numbers, so the canopy's own pose takes over from here):
     * hands in on the reserve, legs together a little forward, chin down.
     */
    static final float COUNT_ARM_X = -0.78F, COUNT_ARM_IN = 0.4F, COUNT_LEG_X = -0.38F, COUNT_HEAD_X = 0.45F;
    /** Under a full round canopy (client.ParachutePose.arms, round, no bank): hands up on the risers, feet together. */
    static final float GRIP_ARM_X = -2.95F, GRIP_ARM_OUT = 0.10F, GRIP_LEG_X = 0.04F;
    /** The roll: elbows in, hands at the chest, chin down, knees a little bent. */
    static final float TUCK_LEG_X = -0.2F;
    /** The arms come in from the risers over this long, then back to the sides by the roll's end. */
    static final float TUCK_TICKS = 10.0F;
    /** Kneeling: legs back along the ground, the body down and leaning in, hands pulling at the lines in front. */
    static final float KNEEL_ARM_X = -1.1F, KNEEL_LEG_X = 1.25F, KNEEL_HEAD_X = 0.35F, KNEEL_LEAN = (float) Math.toRadians(15.0),
            KNEEL_DROP = 0.5F, PULL = 0.5F, PULL_TICKS = 12.0F;
    /** Climbing (CREW's carrier ladder pose, ParatrooperModel): hand over hand, the feet with them, head up. */
    static final float CLIMB_ARM_X = -2.6F, CLIMB_SWING = 0.45F, CLIMB_RATE = 0.55F, CLIMB_ARM_OUT = 0.08F, CLIMB_LEG_X = -0.55F,
            CLIMB_HEAD_X = -0.25F;
    /** The canopy's opening shock: a side to side sway of 12 degrees, this period, about the hands on the risers. */
    static final float SWAY = (float) Math.toRadians(12.0), SWAY_PERIOD = 15.0F, SWAY_PIVOT = 2.0F;
    /** PC-6's landing roll (parachute.ParachuteShape.landingRoll) runs this long; here it is squeezed into LAND_ROLL_TICKS. */
    static final double PC6_ROLL_TICKS = 22.0, ROLL_PIVOT = 0.75;

    /**
     * The key poses, built once (review 8.8 A1: nothing allocated a tick); read only - copied or blended into the target.
     * After every number above (static fields start in the order written).
     */
    private static final float[] SIT = sit(), STANDING = standing(), HOOK = hook(), DOOR = door(), COUNT = count(),
            GRIP = grip(), TUCK = tuck(), KNEEL = kneel();

    /**
     * Which pose to show. {@code act}: the synced one as a pose here (NONE..CLIMB); {@code ticksOffCarrier}: ticks since he
     * was last seen riding a carrier (0 = this is the first tick off it), -1 if never. The door states are stale once he
     * is out (the clear may come a tick after the jump); out of a carrier in the air for the first {@link #EXIT_TICKS} -
     * EXIT; falling without a carrier or a canopy (pushed out of a cabin, never on a carrier, too) - FREEFALL.
     */
    public static int which(int act, boolean onCarrier, boolean onChute, boolean onGround, double vy, int ticksOffCarrier) {
        boolean leftCarrier = !onCarrier && !onGround && ticksOffCarrier >= 0 && ticksOffCarrier < EXIT_TICKS;
        boolean falling = !onCarrier && !onGround && vy < -0.1;
        boolean out = onChute || leftCarrier || falling;
        if (act == LAND_ROLL || act == GATHER || act == CLIMB) {
            return act;
        }
        if ((act == STAND_UP || act == HOOK_UP || act == IN_DOOR) && !out) {
            return act;
        }
        if (onChute) {
            return CANOPY;
        }
        if (leftCarrier) {
            return EXIT;
        }
        return falling ? FREEFALL : NONE;
    }

    /** The pose {@code ticksIn} ticks after it began; {@code time}: the entity's age (CLIMB's hand over hand). A new array. */
    public static float[] target(int pose, float ticksIn, float time) {
        return target(pose, ticksIn, time, new float[N]);
    }

    /** {@link #target(int, float, float)} into {@code p} (all of it written; the client's buffer, review 8.8 A1); {@code p}. */
    public static float[] target(int pose, float ticksIn, float time, float[] p) {
        clear(p);
        float t = Math.max(0.0F, ticksIn);
        switch (pose) {
            case STAND_UP -> {
                // user 11-18 ("伞兵在飞机上没有脚步动画"): the server keeps STAND_UP until HOOK_UP (card M3) - once up, the
                // carrier's own walk / climb is the model's again
                if (t <= STAND_UP_TICKS) {
                    lerp(p, SIT, STANDING, ease(t / STAND_UP_TICKS));
                }
            }
            case HOOK_UP -> {
                lerp(p, STANDING, HOOK, ease(t / HOOK_UP_TICKS));
                legsToModel(p);                          // shuffling up the queue: the carrier's walk moves the legs
            }
            case IN_DOOR -> lerp(p, HOOK, DOOR, ease(t / IN_DOOR_TICKS));
            case EXIT -> exit(p, t);
            case FREEFALL -> copy(p, COUNT);
            case CANOPY -> canopy(p, t);
            case LAND_ROLL -> landRoll(p, t);
            case GATHER -> gather(p, t);
            case CLIMB -> climb(p, time);
            default -> { }
        }
        return p;
    }

    /**
     * One tick of the shown pose towards {@code target}, at most {@link #MAX_STEP} ({@link #MAX_DROP_STEP} for the drop; the
     * pivot at once). A joint the target leaves to the model (NaN) goes back to the model's value {@code model} and is
     * let go once within {@link #RELEASE}; a joint taken from the model starts at its value. In place.
     */
    public static void step(float[] shown, float[] target, float[] model) {
        for (int i = 0; i < N; i++) {
            float s = shown[i], t = target[i], m = model[i];
            if (Float.isNaN(t)) {
                if (Float.isNaN(s) || Float.isNaN(m)) {
                    shown[i] = Float.NaN;
                    continue;
                }
                float n = approach(s, m, limit(i));
                shown[i] = Math.abs(n - m) <= RELEASE ? Float.NaN : n;
            } else {
                shown[i] = approach(Float.isNaN(s) ? (Float.isNaN(m) ? t : m) : s, t, limit(i));
            }
        }
    }

    /**
     * {@link #step(float[], float[], float[])} for a trooper his renderer drew {@code drawnDrop} down last tick (the troop
     * seat's drop; NaN: not known): a drop taken from him now starts there, not at this tick's - out of the seat onto his
     * carrier the tick STAND_UP comes, he rises from the seat's height (no pop up, no dip). {@code model} is left as it was.
     */
    public static void step(float[] shown, float[] target, float[] model, float drawnDrop) {
        float m = model[DROP];
        if (Float.isNaN(shown[DROP]) && !Float.isNaN(drawnDrop)) {
            model[DROP] = drawnDrop;
        }
        step(shown, target, model);
        model[DROP] = m;
    }

    /**
     * What the body pose lets him down on top of his renderer's own drop {@code own} (the troop seat's, else 0) so that he
     * is drawn {@code shownDrop} down in all; 0 when the drop is the renderer's (NaN).
     */
    public static float bodyDrop(float shownDrop, float own) {
        return Float.isNaN(shownDrop) ? 0.0F : shownDrop - own;
    }

    /** Everything left to the model (NONE). */
    public static float[] blank() {
        return clear(new float[N]);
    }

    /** {@code p} made {@link #blank()}; {@code p}. */
    static float[] clear(float[] p) {
        java.util.Arrays.fill(p, 0, PIVOT, Float.NaN);
        p[PIVOT] = (float) ROLL_PIVOT;
        return p;
    }

    /** The legs left to the model (its walk). */
    static void legsToModel(float[] p) {
        for (int i = RL_X; i <= LL_Z; i++) {
            p[i] = Float.NaN;
        }
    }

    static float limit(int i) {
        return i == PIVOT ? Float.MAX_VALUE : i == DROP ? MAX_DROP_STEP : MAX_STEP;
    }

    static float approach(float from, float to, float max) {
        float d = to - from;
        return d > max ? from + max : d < -max ? from - max : to;
    }

    static float ease(float q) {
        q = q < 0.0F ? 0.0F : q > 1.0F ? 1.0F : q;
        return q * q * (3.0F - 2.0F * q);
    }

    // ---- the key poses (joints and body) ----

    static float[] standing() {
        float[] p = blank();
        java.util.Arrays.fill(p, 0, PIVOT, 0.0F);
        return p;
    }

    static float[] sit() {
        float[] p = standing();
        p[RA_X] = SIT_ARM_X;
        p[LA_X] = SIT_ARM_X;
        p[RL_X] = SIT_LEG_X;
        p[LL_X] = SIT_LEG_X;
        p[RL_Y] = SIT_LEG_Y;
        p[LL_Y] = -SIT_LEG_Y;
        p[RL_Z] = SIT_LEG_Z;
        p[LL_Z] = -SIT_LEG_Z;
        p[DROP] = SIT_DROP;
        return p;
    }

    static float[] hook() {
        float[] p = standing();
        p[RA_X] = HOOK_RA_X;
        p[RA_Z] = HOOK_RA_Z;
        p[LA_X] = HOOK_LA_X;
        p[LA_Z] = HOOK_LA_Z;
        p[HEAD_X] = HOOK_HEAD_X;
        return p;
    }

    static float[] door() {
        float[] p = standing();
        p[RA_X] = DOOR_ARM_X;
        p[LA_X] = DOOR_ARM_X;
        p[RA_Z] = DOOR_ARM_OUT;
        p[LA_Z] = -DOOR_ARM_OUT;
        p[RL_X] = DOOR_LEG_X;
        p[LL_X] = DOOR_LEG_X;
        p[HEAD_X] = DOOR_HEAD_X;
        p[LEAN] = DOOR_LEAN;
        p[DROP] = DOOR_DROP;
        return p;
    }

    static float[] count() {
        float[] p = standing();
        p[RA_X] = COUNT_ARM_X;
        p[LA_X] = COUNT_ARM_X;
        p[RA_Z] = -COUNT_ARM_IN;
        p[LA_Z] = COUNT_ARM_IN;
        p[RL_X] = COUNT_LEG_X;
        p[LL_X] = COUNT_LEG_X;
        p[HEAD_X] = COUNT_HEAD_X;
        return p;
    }

    static float[] grip() {
        float[] p = standing();
        p[RA_X] = GRIP_ARM_X;
        p[LA_X] = GRIP_ARM_X;
        p[RA_Z] = GRIP_ARM_OUT;
        p[LA_Z] = -GRIP_ARM_OUT;
        p[RL_X] = GRIP_LEG_X;
        p[LL_X] = GRIP_LEG_X;
        return p;
    }

    static float[] tuck() {
        float[] p = count();
        p[RL_X] = TUCK_LEG_X;
        p[LL_X] = TUCK_LEG_X;
        return p;
    }

    static float[] kneel() {
        float[] p = standing();
        p[RA_X] = KNEEL_ARM_X;
        p[LA_X] = KNEEL_ARM_X;
        p[RL_X] = KNEEL_LEG_X;
        p[LL_X] = KNEEL_LEG_X;
        p[HEAD_X] = KNEEL_HEAD_X;
        p[LEAN] = KNEEL_LEAN;
        p[DROP] = KNEEL_DROP;
        return p;
    }

    // ---- the moving ones ----

    /** From the door to the count; the lean goes 20 -> 35 degrees ({@link #EXIT_PEAK} in) -> upright. */
    static void exit(float[] p, float t) {
        lerp(p, DOOR, COUNT, ease(t / EXIT_TICKS));
        p[LEAN] = t <= EXIT_PEAK ? DOOR_LEAN + (EXIT_LEAN - DOOR_LEAN) * ease(t / EXIT_PEAK)
                : EXIT_LEAN * (1.0F - ease((t - EXIT_PEAK) / (EXIT_TICKS - EXIT_PEAK)));
    }

    /** The joints are PC-7's canopy pose (left to the model); the opening shock sways the body, dying out. */
    static void canopy(float[] p, float t) {
        p[LEAN] = 0.0F;
        p[DROP] = 0.0F;
        p[PIVOT] = SWAY_PIVOT;
        p[ROLL] = t < CANOPY_SWAY_TICKS
                ? SWAY * (float) Math.sin(2.0 * Math.PI * t / SWAY_PERIOD) * (1.0F - t / CANOPY_SWAY_TICKS) : 0.0F;
    }

    /** Arms in from the risers, over onto the right side and back up (PC-6's curve, squeezed), then standing. */
    static void landRoll(float[] p, float t) {
        if (t <= TUCK_TICKS) {
            lerp(p, GRIP, TUCK, ease(t / TUCK_TICKS));
        } else {
            lerp(p, TUCK, STANDING, ease((t - TUCK_TICKS) / (LAND_ROLL_TICKS - TUCK_TICKS)));
        }
        double s = t * PC6_ROLL_TICKS / LAND_ROLL_TICKS;
        if (s > 0.0 && s < PC6_ROLL_TICKS) {
            double rollDeg = s <= 3.0 ? 0.0 : s <= 12.0 ? 80.0 * smooth((s - 3.0) / 9.0) : 80.0 * (1.0 - smooth((s - 12.0) / 10.0));
            double give = s <= 3.0 ? smooth(s / 3.0) : 1.0 - smooth(Math.min(1.0, (s - 3.0) / 4.0));
            p[ROLL] = (float) Math.toRadians(rollDeg);
            p[DROP] = (float) (0.15 * give + 0.45 * Math.sin(Math.toRadians(rollDeg)));
        }
        p[PIVOT] = (float) ROLL_PIVOT;
    }

    /** Down on the knees, hand over hand on the lines (two pulls a hand), up again. */
    static void gather(float[] p, float t) {
        if (t <= KNEEL_TICKS) {
            lerp(p, STANDING, KNEEL, ease(t / KNEEL_TICKS));
        } else if (t >= GATHER_TICKS - KNEEL_TICKS) {
            lerp(p, KNEEL, STANDING, ease((t - (GATHER_TICKS - KNEEL_TICKS)) / KNEEL_TICKS));
        } else {
            copy(p, KNEEL);
            float s = PULL * (float) Math.sin(2.0 * Math.PI * (t - KNEEL_TICKS) / PULL_TICKS);
            p[RA_X] = KNEEL_ARM_X + s;
            p[LA_X] = KNEEL_ARM_X - s;
        }
    }

    static void climb(float[] p, float time) {
        float s = (float) Math.sin(time * CLIMB_RATE);
        copy(p, STANDING);
        p[RA_X] = CLIMB_ARM_X + s * CLIMB_SWING;
        p[LA_X] = CLIMB_ARM_X - s * CLIMB_SWING;
        p[RA_Z] = CLIMB_ARM_OUT;
        p[LA_Z] = -CLIMB_ARM_OUT;
        p[RL_X] = CLIMB_LEG_X - s * CLIMB_SWING;
        p[LL_X] = CLIMB_LEG_X + s * CLIMB_SWING;
        p[HEAD_X] = CLIMB_HEAD_X;
    }

    static double smooth(double q) {
        return q * q * (3.0 - 2.0 * q);
    }

    static void copy(float[] to, float[] from) {
        System.arraycopy(from, 0, to, 0, N);
    }

    static void lerp(float[] to, float[] a, float[] b, float k) {
        for (int i = 0; i < N; i++) {
            to[i] = i == PIVOT ? b[i] : a[i] + (b[i] - a[i]) * k;
        }
    }
}
