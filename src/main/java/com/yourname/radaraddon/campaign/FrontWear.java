package com.yourname.radaraddon.campaign;

/** Server tick state shared by one front slot in either simulation. No world references or absolute deadlines. */
final class FrontWear {
    static final int READY=0, FIELD=1, TOW=2, RECOVER=3;
    static final int WORN=1, BROKEN=2;
    private static final int QUIET=100, FIELD_TIME=360, TOW_TIME=160, RECOVER_TIME=600, COOL=900;
    private int state, left, quiet, cooldown, tracks, turret, towTicks;
    private double loss;
    private boolean manual;

    int state(){return state;}
    int tracks(){return tracks;}
    int turret(){return turret;}
    int remaining(){return left+quiet;}
    int cooldown(){return cooldown;}
    double loss(){return loss;}
    boolean busy(){return state!=READY;}
    boolean pulling(){return state==TOW && quiet==0;}
    boolean canFire(){return !busy() && turret==0 && loss<1;}
    boolean canRequest(){return !busy() && cooldown==0 && loss<1 && (loss>0 || tracks!=0);}
    boolean request(){
        if(!canRequest())return false;
        manual=true;
        start();
        return true;
    }
    private void start(){
        if(loss>=1 || state==TOW || state==RECOVER)return;
        if(loss>=.65){
            state=TOW;left=TOW_TIME;towTicks=0;
        }else if(!busy() && (manual || tracks==BROKEN || loss>=.40 && cooldown==0)){
            state=FIELD;left=FIELD_TIME;
        }
    }

    void impact(double fraction,boolean simulated){
        if(!(fraction>loss))return;
        if(simulated){
            if(loss<.30 && fraction>=.30)tracks=Math.max(tracks,WORN);
            if(loss<.50 && fraction>=.50)turret=Math.max(turret,200);
            if(loss<.65 && fraction>=.65)tracks=BROKEN;
        }
        loss=Math.min(1,fraction);
        quiet=QUIET;
        start();
    }
    void modules(int trackSeverity,int turretTicks){
        if(trackSeverity>tracks){
            tracks=trackSeverity;
            quiet=QUIET;
            start();
        }
        turret=Math.max(turret,turretTicks);
    }

    /** New hits pause work. The caller handles physical repairs only on the completion edge. */
    boolean advance(int elapsed){
        if(elapsed<=0 || loss>=1)return false;
        cooldown=Math.max(0,cooldown-elapsed);
        turret=Math.max(0,turret-elapsed);
        int wait=Math.min(quiet,elapsed);
        quiet-=wait;elapsed-=wait;
        start();
        if(!busy() || elapsed<=0)return false;
        if(state==TOW){
            int pull=Math.min(elapsed,left);
            left-=pull;towTicks+=pull;elapsed-=pull;
            if(left>0)return false;
            state=RECOVER;left=RECOVER_TIME;
        }
        left-=elapsed;
        if(left>0)return false;
        loss=Math.max(0,loss-(state==RECOVER?.65:.35));
        if(loss<1e-6)loss=0;
        tracks=turret=left=0;
        cooldown=COOL;
        manual=false;
        state=READY;
        return true;
    }
    int pull(){
        int meters=towTicks/10;
        towTicks%=10;
        return meters;
    }
    int[] snapshot(){return new int[]{state,left,quiet,cooldown,tracks,turret,towTicks,manual?1:0};}
    void restore(double fraction,int[] fields){
        loss=Double.isFinite(fraction)?Math.max(0,Math.min(1,fraction)):0;
        state=left=quiet=cooldown=tracks=turret=towTicks=0;
        manual=false;
        if(fields.length==8){
            state=bound(fields[0],RECOVER);
            left=bound(fields[1],state==FIELD?FIELD_TIME:state==TOW?TOW_TIME:RECOVER_TIME);
            quiet=bound(fields[2],QUIET);
            cooldown=bound(fields[3],COOL);
            tracks=bound(fields[4],BROKEN);
            turret=bound(fields[5],200);
            towTicks=bound(fields[6],9);
            manual=fields[7]==1 && state!=READY;
            if(left==0)state=READY;
        }
        start();
    }
    private static int bound(int n,int max){return Math.max(0,Math.min(max,n));}
}
