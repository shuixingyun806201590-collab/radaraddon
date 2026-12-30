package com.yourname.radaraddon.campaign;

/** Campaign clock, not server uptime. A casualty cannot undo a completed release. */
final class LiftRules {
    static final int ABOARD=0, FALLING=1, LANDED=2, LOST=3;
    static final int BATCH=60;
    // Covers batching, approach, staging and a second pass. Released cargo has its own landing clock.
    static final int MAX_ABOARD=20*180;
    static boolean overdue(long now,long since){return now-since>=MAX_ABOARD;}
    private LiftRules() {}

    static boolean pair(boolean sameSide,boolean infantry,int slots,long age,double separation) {
        return sameSide && !infantry && slots==1 && age>=0 && age<BATCH && separation>=24 && separation<=900;
    }
    static int shotDown(int state) {return state==ABOARD?LOST:state;}
    static int receipt(int state) {return state==LOST?-1:state==LANDED?1:0;}
    static int fallTicks(double height,boolean soldiers) {
        return Math.max(20,(int)Math.ceil(Math.max(0,height)*20/(soldiers?7.5:11)));
    }
    /** Pull away from the ramp, then ease onto the marked pad without a horizontal snap. */
    static double glide(double p) {
        double u=Math.max(0,Math.min(1,p));
        return 1-(1-u)*(1-u);
    }
    static boolean armorModel(String name){
        return "n90m".equals(name) || "z90m".equals(name) || "n54".equals(name);
    }
    // Reach the planned pad first. A blocked pad may still be retried under the moving ramp.
    static boolean armorWindow(double along,double lateral,double travel) {
        return along<=Math.max(4,travel) && ArmorDropRules.inZone(along,lateral,0,0);
    }
    static boolean crossed(double along,double lateral,double travel) {
        return Math.abs(lateral)<=75 && along>=-Math.max(4,travel) && along<=Math.max(8,travel);
    }
    static boolean wire(int mask,int seat) {return (mask&(1<<seat))!=0;}
    static int survivors(int count,int lost) {
        return Integer.bitCount(((1<<count)-1)&~lost);
    }
}
