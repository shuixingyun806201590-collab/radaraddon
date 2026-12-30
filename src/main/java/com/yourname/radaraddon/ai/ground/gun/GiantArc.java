package com.yourname.radaraddon.ai.ground.gun;

/** Invert trapezoidal tick integration, searching the late root first. Units are blocks per tick. */
public final class GiantArc {
    public static final double REACH=1200;
    public static final int MAX_TICKS=500;
    public static double speed(double[] delta){
        return Math.max(8, Math.min(18,3.4+.012*Math.hypot(delta[0],delta[2])));
    }
    private GiantArc(){}
    public static double sum(double ticks){return (1-Math.pow(.99,ticks))/.01;}
    public static double drop(double ticks){return 4.975*(ticks-sum(ticks))+.025*ticks;}
    private static double residual(double t,double speed2,double[] delta,double[] own,double[] target,double[] dir){
        double k=.995*sum(t);
        double x=(delta[0]+target[0]*t/20)/k-own[0]/20;
        double y=(delta[1]+target[1]*t/20+drop(t))/k-own[1]/20;
        double z=(delta[2]+target[2]*t/20)/k-own[2]/20;
        if(dir!=null){dir[0]=x;dir[1]=y;dir[2]=z;}
        return x*x+y*y+z*z-speed2;
    }
    public static double solve(double[] delta,double[] own,double[] target,double[] dir){
        return solve(delta,own,target,dir,true);
    }
    public static double solve(double[] delta,double[] own,double[] target,double[] dir,boolean highArc){
        if(Math.hypot(delta[0],delta[2])<150)return 0;
        double speed=speed(delta), speed2=speed*speed;
        int start=highArc?MAX_TICKS:12,step=highArc?-2:2;
        double prev=residual(start,speed2,delta,own,target,null);
        for(int t=start+step;t>=12 && t<=MAX_TICKS;t+=step){
            double value=residual(t,speed2,delta,own,target,null);
            if(value<=0 && prev>0){
                double low=t,high=t-step;
                for(int j=0;j<22;j++){
                    double mid=(low+high)*.5;
                    if(residual(mid,speed2,delta,own,target,null)>0)high=mid;else low=mid;
                }
                residual(high,speed2,delta,own,target,dir);
                return high;
            }
            prev=value;
        }
        return 0;
    }
}
