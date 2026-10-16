package com.yourname.radaraddon.rcws;

/** Server sight ray for the stabiliser: the world point the sight rests on, or null when it sees nothing. */
public interface RcwsAimProbe {

    RcwsBallistics.Vec3d hit(RcwsBallistics.Vec3d eye, RcwsBallistics.Vec3d dir);
}
