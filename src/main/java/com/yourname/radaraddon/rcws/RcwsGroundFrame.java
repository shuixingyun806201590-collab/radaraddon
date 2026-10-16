package com.yourname.radaraddon.rcws;

/** A station that is not on a ship: block space is world space. */
public final class RcwsGroundFrame implements RcwsAimFrame {

    public static final RcwsGroundFrame INSTANCE = new RcwsGroundFrame();

    private RcwsGroundFrame() {}

    @Override
    public RcwsBallistics.Vec3d dirToWorld(RcwsBallistics.Vec3d local) {
        return local;
    }

    @Override
    public RcwsBallistics.Vec3d dirToLocal(RcwsBallistics.Vec3d world) {
        return world;
    }

    @Override
    public RcwsBallistics.Vec3d pointToWorld(RcwsBallistics.Vec3d yard) {
        return yard;
    }
}
