package com.yourname.radaraddon.para;

/**
 * PA-3 (user 11-18 "伞兵在飞机上没有脚步动画"), pure: how far a paratrooper riding his cabin carrier walked this tick, for
 * the client's walk animation. Vanilla works a mob's stride out from its own position change during its tick; a rider is
 * put on his vehicle only after his tick (Entity.rideTick, then the vehicle's positionRider), so that change is always 0
 * and the legs stand still (container probe, card 6.3). The carrier lives in shipyard coordinates, so its own change there
 * is the walk along the cabin floor, the plane's flight left out. Only java.lang. Top-level.
 */
public final class ParaWalkAnim {
    private ParaWalkAnim() {}

    /**
     * More than this in one tick is not a step: the carrier's first ticks on the client at a world point, then at its shipyard
     * point (PA-2 probe: millions of blocks), or a reload. The carrier walks {@link ParaRules#CARRIER_SPEED} a tick.
     */
    public static final double MAX_STRIDE = 1.0;

    /**
     * The carrier's level (x / z) change since the last tick, blocks; 0 for none known yet, a jump, or bad numbers. The ladder
     * (y) is left out: climbing has its own pose.
     */
    public static float stride(double px, double pz, double x, double z) {
        double dx = x - px, dz = z - pz, d = Math.sqrt(dx * dx + dz * dz);
        return d <= MAX_STRIDE ? (float) d : 0.0F;               // NaN / infinite fail the test too
    }
}
