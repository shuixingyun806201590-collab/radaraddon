package com.yourname.radaraddon.crew;

/**
 * CREW-P3S (card 3.1, review L1'): the T0 gun scope on the vehicle's gun as the gun sight shows it - from the scope item's
 * {@code CannonScope{DefaultMag, MaxMag, Reticle, RangeZero}} and the side it hangs on; {@code poceId} = the gun's contraption
 * entity id (the client composes the eyepiece from its own copy of it every frame, review M3'). No minimum magnification (the
 * constant {@link #MAG_MIN}) and no traverse sensitivity (client only) in here. Besides the card's fields it carries what the
 * sight packet needs from the same read: the mount's own pitch range (card 3.2; mount-local, up positive, NaN = unknown) and the
 * ballistics of the round in the breech for the mil table (card 1.2; MunitionProbe, the scope's own source). {@code present =
 * false}: no scope on this gun (the P3 sight) - poceId / pitch range / ballistics may still be known. Every instance is clamped
 * to legal values (also one decoded from the network). Pure (no Minecraft). Top-level (packet field source).
 */
public record CrewGunOptics(boolean present, String reticle, float magMax, float magDefault, int rangeZero, int poceId, int side,
                            float pitchMin, float pitchMax, float charge, float gravity, float drag, boolean quadratic) {
    /** Lowest magnification: CannonScopeSettings.MAG_MIN, the floor of CannonScopeClientController's zoom (1x). */
    public static final float MAG_MIN = 1f;
    /** Highest legal magnification (CannonScopeSettings.MAG_MAX). */
    public static final float MAG_CAP = 10f;
    /** Zero range bounds (CannonScopeBallistics.RANGE_MIN / RANGE_MAX, blocks). */
    public static final int RANGE_MAX = 500;
    /** Longest reticle id sent (a custom "tex:ns:path" one included). */
    public static final int RETICLE_MAX = 256;
    /** Ballistics when the round is unknown (FireControlSolver.DEFAULT_CHARGE / _GRAVITY / _DRAG / _QUADRATIC). */
    public static final float CHARGE_DEFAULT = 4f, GRAVITY_DEFAULT = -0.05f, DRAG_DEFAULT = 0.01f;

    public static final CrewGunOptics NONE = new CrewGunOptics(false, "", MAG_MIN, MAG_MIN, 0, -1, 1, Float.NaN, Float.NaN,
            CHARGE_DEFAULT, GRAVITY_DEFAULT, DRAG_DEFAULT, false);

    /** Review L1': finite, {@code MAG_MIN <= magDefault <= magMax <= MAG_CAP}, zero range in range, side -1 / +1. */
    public CrewGunOptics {
        reticle = reticle == null ? "" : reticle.length() > RETICLE_MAX ? reticle.substring(0, RETICLE_MAX) : reticle;
        magMax = Float.isFinite(magMax) ? Math.min(MAG_CAP, Math.max(MAG_MIN, magMax)) : MAG_MIN;
        magDefault = Float.isFinite(magDefault) ? Math.min(magMax, Math.max(MAG_MIN, magDefault)) : MAG_MIN;
        rangeZero = Math.max(0, Math.min(RANGE_MAX, rangeZero));
        side = side < 0 ? -1 : 1;
        if (!Float.isFinite(pitchMin) || !Float.isFinite(pitchMax) || pitchMin > pitchMax) {
            pitchMin = Float.NaN;
            pitchMax = Float.NaN;
        }
        charge = Float.isFinite(charge) && charge > 0 ? charge : CHARGE_DEFAULT;
        gravity = Float.isFinite(gravity) && gravity != 0 ? gravity : GRAVITY_DEFAULT;
        drag = Float.isFinite(drag) && drag > 0 ? drag : DRAG_DEFAULT;
    }

    /** The mount's pitch range is known. */
    public boolean pitchKnown() {
        return !Float.isNaN(pitchMin);
    }
}
