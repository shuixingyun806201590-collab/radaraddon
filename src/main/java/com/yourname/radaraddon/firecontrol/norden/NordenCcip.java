package com.yourname.radaraddon.firecontrol.norden;

/**
 * CCIP-1: impact point of a rack bomb released now from the airborne HUD (user 11-03: "做一个和战争雷霆差不多的CCIP").
 * The HUD's fire key sends AirborneRackFirePacket; the server runs it from its task queue between two ticks, so the bomb is
 * added before the entity loop ({@link NordenBallistics#PHASE_BEFORE_ENTITIES}: it ticks that same tick and gets the
 * level-END launch no-clip gravity from age 1), with the VS snapshot of the tick that just ended. Same release state and fall as
 * NordenBallistics.onGround otherwise. Pure; top-level class.
 */
public final class NordenCcip {
    /** Release phase of a HUD (packet) release. */
    public static final int PHASE = NordenBallistics.PHASE_BEFORE_ENTITIES;

    private NordenCcip() {}

    /** Where a bomb released now lands on the ground; null when it never does. See NordenBallistics.onGround for the arguments. */
    public static NordenImpact releaseNow(double[] spawn, double[] platform, double[] down, double[] hang, double k0, NordenGround ground,
            double fallback, boolean[] estimated) {
        return releaseNow(spawn, platform, down, hang, k0, ground, fallback, estimated, 0);
    }

    /** burstAge > 0: a cluster canister, whose effect point is where it opens in the air (or the ground if it gets there first). */
    public static NordenImpact releaseNow(double[] spawn, double[] platform, double[] down, double[] hang, double k0, NordenGround ground,
            double fallback, boolean[] estimated, int burstAge) {
        return NordenBallistics.onGround(spawn, platform, down, hang, k0, ground, fallback, PHASE, estimated, burstAge);
    }
}
