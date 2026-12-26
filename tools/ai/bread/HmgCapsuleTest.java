package com.yourname.radaraddon.bread.block;

import java.util.Random;

/** Standalone swept-contact regression. Distances use the game's block unit. */
public final class HmgCapsuleTest {
    private static int checks;
    private static void check(boolean ok,String reason) {
        if (!ok) throw new AssertionError(reason);
        checks++;
    }

    private static double shot(double from,double to,double y,double z,double target) {
        return HmgCapsule.first(from,y,z,to,y,z,target-.3,0,-.3,target+.3,1.8,.3);
    }

    private static double distance2(double[] p,double t) {
        double sum=0;
        for (int i=0;i<3;i++) {
            double x=p[i]+(p[i+3]-p[i])*t;
            double d=Math.max(0,Math.max(p[i+6]-x,x-p[i+9]));
            sum+=d*d;
        }
        return sum;
    }

    // Independent convex search for the earliest intersection, including contacts at either end.
    private static double reference(double[] p) {
        double r=.35*.35;
        if (distance2(p,0)<=r) return 0;
        double a=0,b=1;
        for (int i=0;i<95;i++) {
            double l=(2*a+b)/3,rgt=(a+2*b)/3;
            if (distance2(p,l)<distance2(p,rgt)) b=rgt;
            else a=l;
        }
        if (distance2(p,b)>r) return Double.POSITIVE_INFINITY;
        a=0;
        for (int i=0;i<60;i++) {
            double m=(a+b)*.5;
            if (distance2(p,m)<=r) b=m;
            else a=m;
        }
        return b;
    }

    public static void main(String[] args) {
        check(Math.abs(shot(0,8,.9,0,6)-(6-.65)/8)<1.e-10,"first tick");
        check(Math.abs(shot(8,16,.9,0,16)-(8-.65)/8)<1.e-10,"second tick");
        check(shot(0,8,.9,0,3)<shot(0,8,.9,0,6),"nearest regardless of query order");
        check(shot(0,4,.9,0,6)==Double.POSITIVE_INFINITY,"solid clipped segment");
        check(shot(0,8,.9,0,.5)==0 && shot(0,0,.9,0,.5)==0,"inside cap");
        check(shot(0,8,.9,0,8.65)<=1 && !Double.isFinite(shot(0,8,.9,0,8.651)),"far cap");
        check(Double.isFinite(shot(0,8,2.15,0,6)),"grazing");
        check(!Double.isFinite(shot(0,8,2.1,.6,6)),"inflated-box corner false positive");
        check(shot(8,0,.9,.65,6)<1,"reverse tangent");
        check(Math.abs(HmgCapsule.first(0,5.7,0,8,.9,0,7.7,0,-.3,8.3,1.8,.3)-7.35/8)<1.e-10,
                "descending bow gun");
        Random rng=new Random(0x5050);
        double[] p=new double[12];
        int hits=0;
        for (int i=0;i<20_000;i++) {
            for (int axis=0;axis<3;axis++) {
                p[axis]=rng.nextDouble()*10-5;
                p[axis+3]=rng.nextInt(6)==0 ? p[axis] : rng.nextDouble()*10-5;
                p[axis+6]=rng.nextDouble()*3-1.5;
                p[axis+9]=p[axis+6]+rng.nextDouble()*2;
            }
            double t=HmgCapsule.first(p[0],p[1],p[2],p[3],p[4],p[5],p[6],p[7],p[8],p[9],p[10],p[11]);
            double expected=reference(p);
            check(t==expected || Math.abs(expected-t)<1.e-8,"random sweep "+i);
            if (Double.isFinite(t)) hits++;
        }
        System.out.println(checks+" HMG capsule checks passed ("+hits+" random hits)");
    }
}
