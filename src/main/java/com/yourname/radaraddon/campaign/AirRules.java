package com.yourname.radaraddon.campaign;

/** Campaign clock ticks. In particular no wall-clock catch-up while the world is stopped. */
final class AirRules {
    static final int MINUTE=1200, COOLDOWN=5*MINUTE, MAX_FIGHTERS=5, MAX_PAIRS=MAX_FIGHTERS/2, MAX_WAVES=2;
    static final int READY=0, DAMAGED=1, CLOSED=2, TAKEN=3;
    static final int[] CAP={8,2,6}, REPLACE={10*MINUTE,30*MINUTE,15*MINUTE};
    static int status(boolean taken, int holes){
        return taken?TAKEN:holes>=12?CLOSED:holes>=3?DAMAGED:READY;
    }
    static boolean ace(int available,int roll){return available>0 && roll<15;}
    static boolean cap(boolean active,double agl,boolean protectedPlayer,boolean covered,int free){
        return active&&Double.isFinite(agl)&&agl>=200&&!protectedPlayer&&!covered&&free>=2;
    }
    static boolean dispatch(boolean failed,int count,long now,long next,boolean assigned){
        return failed && !assigned && count<MAX_PAIRS && now>=next;
    }
    static double speed(boolean fighter,boolean chase,double pace){
        return fighter?Math.min(150,(chase?150:120)*pace):Math.min(75,60*pace);
    }
    static boolean contains(double[] x,double[] z,double px,double pz){
        boolean inside=false;
        for(int i=0,j=x.length-1;i<x.length;j=i++)
            if((z[i]>pz)!=(z[j]>pz)&&px<(x[j]-x[i])*(pz-z[i])/(z[j]-z[i])+x[i])inside=!inside;
        return inside;
    }
    static int restore(int stock,int kind,long now,long due){
        if(due<=0||now<due)return stock;
        return (int)Math.min(CAP[kind],stock+1+(now-due)/REPLACE[kind]);
    }
    private AirRules(){}
}
