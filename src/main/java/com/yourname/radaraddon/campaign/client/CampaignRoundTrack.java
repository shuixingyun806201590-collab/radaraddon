package com.yourname.radaraddon.campaign.client;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Render-only, in blocks per tick. A strategic snapshot covers about twenty server ticks. */
final class CampaignRoundTrack {
    private long stamp = Long.MIN_VALUE;
    private Vec3 origin, velocity;
    private double received, dx, dy, dz, decay;
    private float heading, elevation, dyaw, dpitch;
    double x, y, z;
    float yaw, pitch, age;

    void update(long tick, Vec3 p, Vec3 v, double now) {
        if (stamp == tick) return; // unrelated strategic delta
        boolean join = stamp < tick && sample(now);
        heading = v.horizontalDistanceSqr() > 1e-9 ? (float)Math.toDegrees(Math.atan2(v.x,v.z)) : yaw;
        elevation = (float)Math.toDegrees(Math.atan2(v.y,v.horizontalDistance()));
        stamp = tick;
        received = now;
        origin = p;
        velocity = v;
        double error = p.distanceToSqr(x,y,z);
        if (join && error <= 128*128) {
            dx=x-p.x; dy=y-p.y; dz=z-p.z;
            dyaw=Mth.wrapDegrees(yaw-heading);
            dpitch=Mth.wrapDegrees(pitch-elevation);
            // Converge without reversing a moving round when a late observation is behind us.
            decay=Math.max(3, 2*(dx*v.x+dy*v.y+dz*v.z)/Math.max(1e-6,v.lengthSqr()));
        } else {
            dx=dy=dz=0;
            dyaw=dpitch=0;
            decay=3;
        }
    }

    boolean sample(double now) {
        if (origin == null || now-received > 40) return false;
        // A normal command window is 20 ticks. Ease to rest over the next 8 ticks if the delta is late.
        double elapsed=Math.max(0,now-received);
        double braking=Math.min(8,Math.max(0,elapsed-20));
        double dt=Math.min(20,elapsed)+braking*(1-braking/16);
        double keep=Math.exp(-dt/decay);
        x=origin.x+velocity.x*dt+dx*keep;
        y=origin.y+velocity.y*dt+dy*keep;
        z=origin.z+velocity.z*dt+dz*keep;
        float angleKeep=(float)Math.exp(-dt/2);
        yaw=heading+dyaw*angleKeep;
        pitch=elevation+dpitch*angleKeep;
        age=(float)(stamp+dt);
        return true;
    }
}
