package com.yourname.radaraddon.dhground.client;

import java.util.function.DoubleBinaryOperator;

/** Screen-space sky probes aligned with projected world up rather than screen Y. */
final class DhGroundHorizonSampler {
    private DhGroundHorizonSampler() {}
    static int sample(DoubleBinaryOperator elevation,double target,float[] pts,float[] up) {
        double dx=elevation.applyAsDouble(.25,0)-elevation.applyAsDouble(-.25,0);
        double dy=elevation.applyAsDouble(0,.25)-elevation.applyAsDouble(0,-.25);
        double len=Math.hypot(dx,dy);
        up[0]=0; up[1]=1;
        if(!Double.isFinite(len)||len<1e-8||!Double.isFinite(target)) return 0;
        double ux=dx/len,uy=dy/len,tx=uy,ty=-ux;
        up[0]=(float)ux; up[1]=(float)uy;
        int count=0;
        double extent=Math.abs(tx)+Math.abs(ty);
        for(int i=0;i<8;i++) {
            double s=(-.875+.25*i)*extent,px=s*tx,py=s*ty;
            double lo=-3,hi=3;
            if(Math.abs(ux)>1e-8) {
                double a=(-1-px)/ux,b=(1-px)/ux;
                lo=Math.max(lo,Math.min(a,b)); hi=Math.min(hi,Math.max(a,b));
            } else if(Math.abs(px)>1) continue;
            if(Math.abs(uy)>1e-8) {
                double a=(-1-py)/uy,b=(1-py)/uy;
                lo=Math.max(lo,Math.min(a,b)); hi=Math.min(hi,Math.max(a,b));
            } else if(Math.abs(py)>1) continue;
            if(hi<lo) continue;
            double a=elevation.applyAsDouble(px+lo*ux,py+lo*uy)-target;
            double b=elevation.applyAsDouble(px+hi*ux,py+hi*uy)-target;
            if(!Double.isFinite(a)||!Double.isFinite(b)||a>0||b<0) continue;
            for(int k=0;k<12;k++) {
                double mid=(lo+hi)*.5,v=elevation.applyAsDouble(px+mid*ux,py+mid*uy)-target;
                if(!Double.isFinite(v)) {lo=Double.NaN;break;}
                if(v<0) lo=mid; else hi=mid;
            }
            if(!Double.isFinite(lo)) continue;
            double q=(lo+hi)*.5;
            pts[2*count]=(float)Math.max(0,Math.min(1,(px+q*ux)*.5+.5));
            pts[2*count+1]=(float)Math.max(0,Math.min(1,(py+q*uy)*.5+.5));
            count++;
        }
        return count;
    }
}
