package com.yourname.radaraddon.campaign.soldier;

import com.yourname.radaraddon.client.bread.BreadHmgAnim;

/** All positions are in 32nds of a block. The renderer and offline turntable share these transforms. */
public final class KitShape {
    private KitShape() {}
    @FunctionalInterface public interface Joint {
        void rotate(int node,double pitch,double yaw,double roll);
    }
    public static double smooth(double x) {
        x=Math.max(0,Math.min(1,x));
        return x*x*(3-2*x);
    }
    public static double open(long start,double tick) {
        if(start==0)return 0;
        double f=smooth((tick-Math.abs(start))/40);
        return start<0?1-f:f;
    }
    private static double step(double x,double a,double b) {return smooth((x-a)/(b-a));}
    private static double pulse(double x,double a,double b,double c,double d) {
        return step(x,a,b)-step(x,c,d);
    }
    private static double dip(double open,double reload) {
        return open<.99 ? 0 : BreadHmgAnim.reloadDip(reload*80,80);
    }
    // Keep head, legs and terrain compensation on the base rig. Mirror the hands on deployment.
    public static void pose(Joint j,double t,double reload) {
        double spread=pulse(t,.02,.19,.5,.84),reach=pulse(t,.28,.5,.65,.92);
        double lift=dip(t,reload)/20;
        double bend=step(t,.55,.92);
        j.rotate(0,6+37*t+44*reach+lift*28,-14*t,-60*spread);
        j.rotate(1,14+23*t+lift*6,0,6*t);
        j.rotate(2,8+34*t+33*reach+lift*26,15*t,55*spread);
        j.rotate(3,13+30*t+lift*7,0,-9*t);
        j.rotate(4,-10*bend+lift*4,0,0);
    }
    // Original Bread stand-high I. Pivot at (8,17,13) in its 16-unit block model.
    // Each transform positions that same pivot in the actor's 32-unit coordinates.
    public static final String BREAD_MODEL="heavymachinegunstandhigh";
    public static final int GUN=0, BOX=1, STAND=2;
    public static final int PX=8, PY=17, PZ=13;
    @FunctionalInterface public interface BreadParts {
        void part(int part,double x,double y,double z,double pitch);
    }
    public static void bread(BreadParts sink,double t,double reload) {
        // The feed strip belongs to the box. Keep it attached to the gun in transit.
        double around=pulse(t,.01,.2,.55,.88);
        double front=step(t,.18,.58);
        double join=step(t,.48,.89);
        double swing=step(t,.41,.83);
        double a=90*(1-swing);
        double down=step(t,.80,1);
        double x=-4*(1-join)-20*around;
        double y=36+7*pulse(t,.1,.36,.63,.95)-2*down;
        // Rotate about the rear grip instead of swinging it through the operator.
        double z=19-37*front-25*Math.cos(Math.toRadians(a));
        // BreadHmgRenderer keeps the box on the mount while the receiver dips.
        sink.part(GUN,x,y,z,a-dip(t,reload));
        sink.part(BOX,x,y,z,a);
        sink.part(STAND,11*(1-join)+10*around,34+8*(1-step(t,.5,.88)),
                14-32*front-25*step(t,.56,.87),0);
    }
}
