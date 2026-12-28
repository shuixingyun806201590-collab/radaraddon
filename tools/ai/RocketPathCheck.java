package com.yourname.radaraddon.bombsight;

import com.yourname.radaraddon.fleet.S25OPhysics;

/** java -ea. Compare the HUD scratch integrator to live per-tick rules, without a level or Forge. */
public final class RocketPathCheck {
    private static void near(double a, double b) {
        if (!(Math.abs(a-b) < 1e-7)) throw new AssertionError(a + " != " + b);
    }

    public static void main(String[] args) {
        RocketPath p = new RocketPath();
        p.reset(1, 50, 7, 1.5, -.2, 4);
        double vx = p.vx, vy = p.vy, vz = p.vz;
        for (int i=0; i<300; i++) {
            double[] v = S25OPhysics.step(vx,vy,vz,i,false);
            p.advance(true, 0, 0, 0, 0, 0);
            near(p.vx,vx=v[0]); near(p.vy,vy=v[1]); near(p.vz,vz=v[2]);
        }
        p.reset(0,80,0,0,0,4);
        for (int i=0; i<14; i++) p.advance(false,4.6,14,.10,.998,.005);
        near(p.y,80); near(p.vz,4.6);
        p.advance(false,4.6,14,.10,.998,.005);
        near(p.vy,-.005); near(p.vz,4.6*.998);
        p.reset(0,80,0,1,0,12.5);
        for(int i=0;i<50;i++) p.advance(false,Double.POSITIVE_INFINITY,0,0,1,.03);
        near(p.x,50); near(p.y,80-.03*49*25); near(p.z,625);
        System.out.println("PASS powered and ballistic pods, carrier velocity, S25 and far rockets");
    }
}
