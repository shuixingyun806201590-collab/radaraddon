package com.yourname.radaraddon.ai.ground.debris;

import java.util.random.RandomGenerator;

/** Sample once per inert fragment on the server. Clients interpolate the saved rigid-body pose. */
record DebrisTumble(double x,double z,double roll,double yaw,double pitch) {
    static DebrisTumble sample(RandomGenerator random) {
        double heading=random.nextDouble(2*Math.PI);
        double drift=random.nextDouble(2.4,3.6);
        double axis=random.nextDouble(2*Math.PI);
        double tumble=random.nextDouble(.7,2.1);
        return new DebrisTumble(drift*Math.cos(heading),drift*Math.sin(heading),
                tumble*Math.cos(axis),random.nextDouble(-1.5,1.5),tumble*Math.sin(axis));
    }
}
