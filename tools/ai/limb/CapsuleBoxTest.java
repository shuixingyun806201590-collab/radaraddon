package com.yourname.radaraddon.limb;

import java.util.Random;

/** Standalone, no game classes. Run with javac -d out -sourcepath src/main/java tools/ai/limb/CapsuleBoxTest.java. */
public final class CapsuleBoxTest {
    private static final LimbCapsuleBox BOX = new LimbCapsuleBox();
    private static final double[] hit = new double[5];

    private static void near(double value, double expected, String name) {
        if (!(Math.abs(value-expected) < 1.e-7)) throw new AssertionError(name+" "+value+" != "+expected);
    }

    private static double square(double v) {
        return v*v;
    }

    private static double distance(double x, double y, double z) {
        return Math.sqrt(square(x-Math.max(0, Math.min(1,x)))+square(y-Math.max(0, Math.min(1,y)))
                +square(z-Math.max(0, Math.min(1,z))));
    }

    private static double at(double t, double ax, double ay, double az, double bx, double by, double bz) {
        return distance(ax+t*(bx-ax), ay+t*(by-ay), az+t*(bz-az));
    }

    /** Independent reference: convex 1D minimization of unsigned distance to the unit box. */
    private static double reference(double ax, double ay, double az, double bx, double by, double bz) {
        double lo=0, hi=1;
        for (int i=0; i<70; i++) {
            double l=(2*lo+hi)/3, h=(lo+2*hi)/3;
            if (at(l,ax,ay,az,bx,by,bz) < at(h,ax,ay,az,bx,by,bz)) hi=h;
            else lo=l;
        }
        return at((lo+hi)*.5,ax,ay,az,bx,by,bz);
    }

    public static void main(String[] args) {
        hit[0] = .28;
        BOX.test(-3,1.6,.5,7,1.6,.5,.5, 0,0,0,1,1,1,false,hit);
        near(hit[0],.1,"parallel");
        near(hit[2],1,"normal");
        near(hit[4],.35,"parallel lever");
        BOX.test(-3,1.5,.5,7,1.5,.5,.5, 0,0,0,1,1,1,false,hit);
        near(hit[0],0,"tangent replaces further contact");
        BOX.test(-9,.5,.5,7,.5,.5,.45, .423,0,0,.425,1,1,false,hit);
        near(hit[0],-.95,"thin wall crossing, both ends clear");
        near(hit[4],9.424/16,"thin wall contact point");
        hit[0] = .28;
        BOX.test(-9,.5,.5,.03,.5,.5,.45, 0,0,0,1,1,1,false,hit);
        near(hit[0],-.48,"tip inside");
        near(hit[1],-1,"tip outward");
        near(hit[4],1,"tip lever");
        hit[0] = .28;
        BOX.test(1.5,.5,.5,4,.5,.5,.71, 0,0,0,1,1,1,true,hit);
        near(hit[0],.28,"fixed mount ignored");
        BOX.test(1.5,.5,.5,4,.5,.5,.71, 4.5,0,0,5,1,1,true,hit);
        near(hit[0],-.21,"fixed segment tip still collides");
        hit[0] = .28;
        BOX.test(1.2,.5,.5,1.2,.5,.5,.24, 0,0,0,1,1,1,false,hit);
        near(hit[0],-.04,"sphere");
        hit[0] = .28;
        BOX.test(1.4,1.3,.5,2,2,.5,.4, 0,0,0,1,1,1,false,hit);
        near(hit[0],.1,"edge");
        near(hit[1],.8,"edge x");
        near(hit[2],.6,"edge y");

        Random random = new Random(1227);
        int cases = 30000;
        for (int i=0; i<cases; i++) {
            double ax=random.nextDouble()*6-2.5, ay=random.nextDouble()*6-2.5, az=random.nextDouble()*6-2.5;
            double bx=i%7==0 ? ax : random.nextDouble()*6-2.5;
            double by=i%11==0 ? ay : random.nextDouble()*6-2.5;
            double bz=i%13==0 ? az : random.nextDouble()*6-2.5;
            double r=.2+random.nextDouble()*3.5;
            double offset=i%2==0 ? 23000000 : 0; // VS shipyard
            hit[0] = 40;
            BOX.test(ax+offset,ay,az-offset,bx+offset,by,bz-offset,r, offset,0,-offset,offset+1,1,1-offset,false,hit);
            double ref = reference(ax,ay,az,bx,by,bz);
            near(Math.max(0,hit[0]+r),ref,"axis/box distance");
            near(square(hit[1])+square(hit[2])+square(hit[3]),1,"unit normal");
            if (!(hit[4]>=0 && hit[4]<=1)) throw new AssertionError("fraction outside segment");
            double x=hit[1]*hit[0], y=hit[2]*hit[0], z=hit[3]*hit[0];
            near(reference(ax-x,ay-y,az-z,bx-x,by-y,bz-z),r,"translation to tangency");
            near(at(hit[4],ax-x,ay-y,az-z,bx-x,by-y,bz-z),r,"projected contact");
        }
        System.out.println("Capsule boxes: thin wall, root, sphere, edge, tangency and "+cases+" random cases passed");
    }
}
