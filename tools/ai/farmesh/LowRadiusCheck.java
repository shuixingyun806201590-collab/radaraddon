package com.yourname.radaraddon.dhground.client;

/** Compile with DhGroundHighAir.java; run twice, with and without
 * -Dradar.farmesh.opt.noLowRadiusRestore=true. No Forge/GL needed. */
public final class LowRadiusCheck {
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
    private static boolean near(double a, double b) {
        return Math.abs(a-b) < 1e-8 * Math.max(1.0, Math.abs(b));
    }
    public static void main(String[] args) {
        boolean off = Boolean.getBoolean("radar.farmesh.opt.noLowRadiusRestore");
        for (double radius : new double[]{3000000,5000000}) {
            double last = 0;
            for (int h=-100;h<=100000;h+=10) {
                double r=DhGroundHighAir.visualRadius(radius,h);
                check(Double.isFinite(r) && r>=300000-0.001 && r<=radius+0.001, "radius range");
                check(r+0.001>=last,"radius monotonic");
                if (h<=2000) check(near(r,off?radius:300000),"low radius");
                if (h>=8000 || off) check(near(r,radius),"high radius or opt-out");
                if (h<=2000) check(DhGroundHighAir.weight(h)==0 && DhGroundHighAir.skyWeight(h)==0,"low air gate");
                last=r;
            }
            for(double edge:new double[]{2000,8000}) {
                double left=1/DhGroundHighAir.visualRadius(radius,edge-0.01);
                double right=1/DhGroundHighAir.visualRadius(radius,edge+0.01);
                check(Math.abs(left-right)<1e-12,"curvature continuity");
            }
            check(near(DhGroundHighAir.visualRadius(radius,Double.NaN),radius),"NaN fallback");
        }
        check(near(DhGroundHighAir.visualRadius(6400000,1000),6400000),"custom radius");
        System.out.println("LowRadiusCheck PASS (opt-out="+off+")");
    }
}
