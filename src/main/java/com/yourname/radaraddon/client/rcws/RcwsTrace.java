package com.yourname.radaraddon.client.rcws;

import com.yourname.radaraddon.rcws.RcwsBallistics;

/** Client-only tracer state. Top-level so EventBus scanning does not see an inner type. */
final class RcwsTrace {
    final int id;
    final RcwsBallistics.Spec spec;
    RcwsBallistics.Vec3d pos;
    RcwsBallistics.Vec3d vel;
    int age;
    long tick;
    boolean dead;
    double terminalLength;

    RcwsTrace(int id, RcwsBallistics.Spec spec, RcwsBallistics.Vec3d pos, RcwsBallistics.Vec3d vel, int age, long tick) {
        this.id = id;
        this.spec = spec;
        this.pos = pos;
        this.vel = vel;
        this.age = age;
        this.tick = tick;
    }
}
