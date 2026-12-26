package com.yourname.radaraddon.limb.core;

/** Immutable guidance passed from the server to the existing VS foot controller. All heights are COM heights. */
public record S50Flight(double start, double apex, double x, double y, double z, double arrival, boolean glide) {
    public static final double GRAVITY = 2.1, APPROACH = 5, PUSH = .12, TIMEOUT = 21;
    private static final double G = CoreHull.G, CONTACT = 9;

    public static double height(double distance) {
        return Math.max(16, Math.min(80, 16 + .65 * distance));
    }

    public static S50Flight start(double now, double originY, double distance, double x, double y, double z) {
        return start(now,originY,originY,distance,x,y,z);
    }

    /** Measure height from the higher standing surface. The launch may start with the legs compressed. */
    public static S50Flight start(double now,double originY,double standY,double distance,double x,double y,double z) {
        double peak = Math.max(Math.max(originY, standY), y) + height(distance);
        // A short push ramps speed from zero. The free arc begins about half a stroke later.
        double rise = PUSH*.5 + Math.sqrt(2 * (peak-originY) / G);
        double fall = Math.sqrt(2 * (peak-y) / (GRAVITY*G));
        return new S50Flight(now, peak, x, y, z, now + rise + fall, false);
    }

    public S50Flight descend(double x, double y, double z) {
        return new S50Flight(start, apex, x, y, z, arrival, true);
    }

    public boolean valid(double now) {
        return Double.isFinite(now + start + apex + x + y + z + arrival) && now >= start && now-start < TIMEOUT;
    }

    /** Physics substep. VS already supplies -G. Apply only the additional acceleration at the COM. */
    void apply(double now, double dt, double age, CoreState s, CoreHull h) {
        if (!valid(now) || !(s.mass > 0) || !Double.isFinite(s.mass)) return;
        double vy=s.v[1], gap=s.p[1]-y;
        boolean push=!glide && age<PUSH && now-start<.30;
        if (push) {
            // Symplectic Euler advances with the NEW velocity. Solve the remaining coast
            // height including that first substep, so 60 and 120 Hz reach the same roof.
            double half=G*dt*.5;
            double speed=Math.sqrt(2*G*Math.max(0,apex-s.p[1])+half*half)-half;
            double drive=(speed-vy)/Math.max(dt,PUSH-age);
            h.launchForce=s.mass*Math.min(44*G,Math.max(0,G+drive));
        } else if (vy<0) {
            if (gap>APPROACH) {
                h.launchForce=-s.mass*G*(GRAVITY-1);
            } else if (vy < -CONTACT) {
                // Dissipate excess energy over only the last five metres. Keep enough
                // speed to compress the legs, and never hover above a missing column.
                double brake=(vy*vy-CONTACT*CONTACT)/(2*Math.max(.05,gap));
                double limit=Math.min(60*G,(-CONTACT-vy)/dt);
                h.launchForce=s.mass*(G+Math.min(limit,brake));
            }
        }

        double dx=x-s.p[0], dz=z-s.p[2], distance=Math.max(.01,Math.hypot(dx,dz));
        // Launch toward the pad, coast, then brake at a bounded horizontal deceleration.
        double time=Math.max(.18,arrival-now-.44);
        double speed=Math.min(25,Math.min(distance/time,Math.sqrt(36*distance)));
        double gain=push ? 1/Math.max(dt,PUSH-age) : 10;
        double ax=(dx*speed/distance-s.v[0])*gain, az=(dz*speed/distance-s.v[2])*gain;
        double cap=Math.min(1,(push ? 22*G : 36)/Math.max(.01,Math.hypot(ax,az)));
        h.glideX=s.mass*ax*cap;
        h.glideZ=s.mass*az*cap;
    }
}
