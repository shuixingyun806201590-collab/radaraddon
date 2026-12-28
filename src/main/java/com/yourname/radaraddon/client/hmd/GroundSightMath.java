package com.yourname.radaraddon.client.hmd;

import com.yourname.radaraddon.fleet.S25OPhysics;

/** One scratch trajectory for the active sight. Positions in blocks, velocities in blocks per game tick. */
final class GroundSightMath {
    double x, y, z, vx, vy, vz, distance;
    int age;

    void reset(double x, double y, double z, double vx, double vy, double vz) {
        this.x=x; this.y=y; this.z=z;
        this.vx=vx; this.vy=vy; this.vz=vz;
        distance=0; age=0;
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

    /** Cue only. Require a crossing along the actual horizontal flight path, including quantisation error. */
    static String release(double dx, double dz, double vx, double vz, double step) {
        double speed = Math.hypot(vx, vz);
        if (!(speed > .05)) return null;
        double along = (dx*vx + dz*vz) / speed, cross = (dx*vz - dz*vx) / speed;
        if (Math.abs(cross) > Math.max(6, step * .5)) return "CCRP ALIGN";
        if (Math.abs(along) <= Math.max(speed, step * .5)) return "CCRP NOW";
        if (along < 0) return "CCRP PAST";
        long ds = Math.round(along / speed * .5);
        return "CCRP " + ds/10 + "." + ds%10 + "s";
    }
}
