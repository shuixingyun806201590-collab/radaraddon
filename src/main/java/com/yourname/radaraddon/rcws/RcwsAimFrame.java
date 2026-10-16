package com.yourname.radaraddon.rcws;

/**
 * The weapon station's own carrier, as the server sees it this tick. Directions have no translation.
 * Any method may return null when the carrier transform is not available.
 * Always built from the station's block position, never from where the operator stands.
 */
public interface RcwsAimFrame {

    RcwsBallistics.Vec3d dirToWorld(RcwsBallistics.Vec3d local);

    RcwsBallistics.Vec3d dirToLocal(RcwsBallistics.Vec3d world);

    RcwsBallistics.Vec3d pointToWorld(RcwsBallistics.Vec3d yard);
}
