package com.yourname.radaraddon.ai.tac;

/** Per-weapon sight and trigger. Only a confirmed spawn commits a round. */
final class HeliTrigger {
    final int acquire, interval;
    long start=-1, next;
    int burst;
    boolean interrupted, ready;
    HeliTrigger(int acquire,int interval){this.acquire=acquire;this.interval=interval;}

    void reset(){
        if(burst>0)interrupted=true;
        burst=0;
        start=-1;
        ready=false;
    }
    boolean track(long tick,boolean aligned,boolean hold){
        if(!aligned){reset();return false;}
        if(start<0)start=tick;
        int delay=interrupted && interval==80?50:acquire;
        ready=tick-start>=delay && tick>=next;
        return ready && !hold;
    }
    void fired(long tick,int count,boolean continuous){
        next=tick+interval;
        interrupted=false;
        if(continuous)return;
        ready=false;
        if(burst==0)burst=Math.max(1,count);
        if(--burst==0)start=-1;
    }
}
