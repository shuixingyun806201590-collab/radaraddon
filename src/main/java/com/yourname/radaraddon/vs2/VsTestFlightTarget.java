package com.yourname.radaraddon.vs2;

/** One atomically published, immutable server-to-physics command; all units are seconds/metres. */
record VsTestFlightTarget(long token, long expiresAt, double vx, double vy, double vz,
                          double qx, double qy, double qz, double qw,
                          boolean holding, double hx, double hy, double hz) {
    boolean fresh(long now) { return expiresAt - now > 0; }
    double[] attitude() { return new double[]{qx, qy, qz, qw}; }
}
