package com.yourname.radaraddon.campaign.soldier;

/**
 * SOLDIER-4A-S (user 11-18: "动作有点卡一卡的"): the client's smoothing rules, pure. A change of drawn clip (another model, or
 * the same model's clip restarted) blends every node from what was last drawn over {@link #BLEND} ticks (smoothstep); the drawn
 * body yaw follows the entity's within {@link #YAW_MAX} degrees a tick; the fallback prone lay and crouch squat ease in and out;
 * a shot kicks the model back for a few ticks. Used by the renderer (client thread) on the soldier's own fields. Pure Java,
 * top-level.
 */
public final class SoldierBlend {
    /** Ticks a clip change takes to blend. */
    public static final float BLEND = 4;
    /** Drawn body yaw: at most this many degrees a tick, first-order follow with this time constant (ticks). */
    public static final float YAW_MAX = 30, YAW_TAU = 0.5f;
    /** Fallback prone: lying down / getting up (ticks); crouch: down / up. */
    public static final float FLAT_DOWN = SoldierPose.PRONE_DROP, FLAT_UP = 8, CROUCH_DOWN = 4, CROUCH_UP = 4;
    /** Recoil: up to full over the first tick after a shot, back to none over the next KICK_FALL ticks. */
    public static final float KICK_RISE = 1, KICK_FALL = 3;
    /** A frame gap above this many ticks is a hitch: drawn as a first frame (targets taken as they are). */
    public static final float MAX_DT = 4;

    private SoldierBlend() {}

    /** Blend progress 0..1 (smoothstep) this long after a clip change. */
    public static float weight(float sinceChange) {
        if (!(sinceChange > 0)) return 0;
        if (sinceChange >= BLEND) return 1;
        float u = sinceChange / BLEND;
        return u * u * (3 - 2 * u);
    }

    /** Degrees wrapped to [-180, 180). */
    public static float wrap(float a) {
        if (a >= -180f && a < 180f) return a;
        float r = (a + 180f) % 360f;
        if (r < 0) r += 360f;
        return r - 180f;
    }

    static double wrap(double d) {
        d %= 360;
        return d >= 180 ? d - 360 : d < -180 ? d + 360 : d;
    }

    /** Angle from -> to by the short way, w of the way (0..1). */
    public static float angle(float from, float to, float w) {
        return from + wrap(to - from) * w;
    }

    /** The drawn yaw after dt ticks: a first-order follow of target, at most maxPerTick degrees a tick; dt <= 0: unchanged. */
    public static float approachYaw(float current, float target, float dt, float maxPerTick, float tau) {
        if (!(dt > 0)) return current;
        float diff = wrap(target - current);
        float step = diff * (float) (1 - Math.exp(-dt / tau));
        float cap = maxPerTick * dt;
        if (step > cap) step = cap;
        if (step < -cap) step = -cap;
        return current + step;
    }

    /** How far into lying (or squatting) 0..1 after dt ticks toward on / off: down over downTicks, up over upTicks. */
    public static float amount(float current, boolean on, float dt, float downTicks, float upTicks) {
        if (!(dt > 0)) return current;
        if (on) return Math.min(1f, current + dt / downTicks);
        return Math.max(0f, current - dt / upTicks);
    }

    /** Recoil 0..1 this long after a shot that started from startValue (a burst keeps it up instead of dropping it to 0). */
    public static float kick(float sinceShot, float startValue) {
        if (sinceShot < 0 || sinceShot >= KICK_RISE + KICK_FALL) return 0;
        if (sinceShot < KICK_RISE) return startValue + (1 - startValue) * (sinceShot / KICK_RISE);
        float u = (sinceShot - KICK_RISE) / KICK_FALL;
        return (1 - u) * (1 - u);
    }

    /** Ticks since the last drawn frame, or -1 for "draw as a first frame": never drawn (NaN), entity rebuilt (negative), a hitch. */
    public static float clampDt(float age, float lastAge) {
        if (Float.isNaN(lastAge)) return -1;
        float dt = age - lastAge;
        if (dt < 0 || dt > MAX_DT) return -1;
        return dt;
    }

    /** A fired-counter value seen while the entity is brand new (its spawn data) is not a shot. */
    public static boolean shot(int entityTick) {
        return entityTick > 0;
    }
}
