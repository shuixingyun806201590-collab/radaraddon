package com.yourname.radaraddon.shipyard;

/** One production line per owner in this save. Finished stock occupies its slot until claimed. */
final class FactoryRules {
    static final int CAP=8;
    static int minutes(int x,int y,int z){
        double volume=(double)x*y*z;
        if(x<=0 || y<=0 || z<=0)throw new IllegalArgumentException("Invalid dimensions");
        return 30+(int)Math.round(150*Math.min(1,Math.sqrt(volume/320000)));
    }
    static int unit(int minutes,int market){
        if(minutes<30 || minutes>180 || market<=0)throw new IllegalArgumentException("Invalid appraisal");
        // Never undercut a TAOV bill of materials, even for a compact expensive design.
        return Math.max(market,3000+(minutes-30)*17000/150);
    }
    static int total(int used,int count,int unit){
        if(used<0 || count<=0 || count>CAP || used>CAP-count || unit<=0 || unit>Integer.MAX_VALUE/count)return -1;
        return count*unit;
    }
    static long due(long now,long previous,int minutes){
        return Math.addExact(Math.max(now,previous),minutes*60000L);
    }
    static int stage(long now,long finish,int minutes){
        long duration=minutes*60000L;
        if(now>=finish)return 5;
        if(now<=finish-duration)return 0;
        long pct=(now-(finish-duration))*100/duration;
        return pct<25?0:pct<47?1:pct<68?2:pct<86?3:4;
    }
}
