package com.yourname.radaraddon.carrier;

final class Frame {
    int t;
    double x, y, z;
    float yaw, pitch, roll, course, bodyYaw;
    double vx, vy, vz, spd, hspd;
    String state;
    int xferStage;
    boolean orbitTransit;
    double moveSpeed, phase, radius, orbitCx, orbitCz;
    String xferKind, tag;
}
