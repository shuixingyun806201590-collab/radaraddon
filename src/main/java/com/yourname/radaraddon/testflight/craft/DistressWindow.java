package com.yourname.radaraddon.testflight.craft;

import java.util.Arrays;

/** Eight server ticks. Never add physical losses to virtual damage from the same hit. */
public final class DistressWindow {
    public static final int TICKS=8;
    private final long[] times=new long[TICKS+1];
    private final double[] mass=new double[TICKS+1], debit=new double[TICKS+1];
    private long hit=Long.MIN_VALUE;

    public DistressWindow(){Arrays.fill(times,Long.MIN_VALUE);}
    void clear() {
        hit=Long.MIN_VALUE;
        Arrays.fill(times,Long.MIN_VALUE);
        Arrays.fill(mass,0);
        Arrays.fill(debit,0);
    }
    private int slot(long now){
        int i=Math.floorMod(now,times.length);
        if(times[i]!=now){
            times[i]=now;
            mass[i]=debit[i]=0;
        }
        return i;
    }
    public void damage(long tick,double fraction){
        if(tick<0 || !Double.isFinite(fraction) || fraction<0)return;
        hit=Math.max(hit,tick);
        debit[slot(tick)]+=Math.min(1,fraction);
    }
    public boolean recent(long now){return hit>=0 && hit<=now && now-hit<TICKS;}
    public boolean sample(long now,double kg){
        boolean known=kg>0 && Double.isFinite(kg);
        if(known)mass[slot(now)]=kg;
        if(!recent(now))return false;
        double peak=0, loss=0;
        for(int i=0;i<times.length;i++){
            if(times[i]<0 || times[i]>now || now-times[i]>TICKS)continue;
            peak=Math.max(peak,mass[i]);
            if(now-times[i]<TICKS)loss+=debit[i];
        }
        return loss>=.55 || known && peak>0 && kg<=peak*.45;
    }
}
