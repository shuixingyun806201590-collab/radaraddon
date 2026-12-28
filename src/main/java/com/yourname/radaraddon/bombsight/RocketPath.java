package com.yourname.radaraddon.bombsight;

import com.yourname.radaraddon.fleet.S25OPhysics;

/** One scratch trajectory for the active sight. Positions in blocks, velocities in blocks per game tick. */
final class RocketPath {
    double x, y, z, vx, vy, vz, distance;
    int age;

    void reset(double x, double y, double z, double vx, double vy, double vz) {
        this.x=x; this.y=y; this.z=z;
        this.vx=vx; this.vy=vy; this.vz=vz;
        distance=0; age=0;
    }

    static double crossing(double fromY, double toY, double ground) {
        if (!(toY < fromY && fromY >= ground && toY <= ground)) return -1;
        return (fromY - ground) / (fromY - toY);
    }

    void advance(boolean heavy, double cap, int burn, double boost, double drag, double fall) {
        double speed = Math.sqrt(vx*vx + vy*vy + vz*vz);
        if (heavy) {
            double k = S25OPhysics.speedFactor(speed, age, false);
            vx *= k; vy = vy*k - S25OPhysics.GRAVITY; vz *= k;
            speed = Math.sqrt(vx*vx + vy*vy + vz*vz);
        }
        x+=vx; y+=vy; z+=vz; distance+=speed; age++;
        if (heavy) return;
        double next = Math.min(age <= burn ? speed + boost : speed * drag, cap);
        double factor = speed > 1e-8 ? next / speed : 1;
        vx*=factor; vy=vy*factor - (age <= burn ? 0 : fall); vz*=factor;
    }

}
