package com.yourname.radaraddon.campaign.front;

import java.util.ArrayDeque;
import static com.yourname.radaraddon.campaign.front.FrontAge.HOUR;

/** One opposed city pair. A campaign hour excludes pauses, offline time and empty servers. */
public final class FrontPressure {
    private final long seed;
    private final ArrayDeque<Long> hits=new ArrayDeque<>();
    private long sample=-1;
    private double heat,base,tilt,extra;
    // Supply is sampled by the server, never reconstructed from kills. Zero preserves old fronts.
    private int morale;
    public FrontPressure(long seed){this.seed=seed;}
    public void morale(int value){morale=Math.max(-100,Math.min(100,value));}
    public int morale(){return morale;}
    public void kill(long now){
        if(hits.size()>=2048)hits.removeFirst();
        hits.addLast(now);sample=-1;
    }
    public long[] history(){return hits.stream().mapToLong(Long::longValue).toArray();}
    public void restore(long now,long[] values){
        for(long t:values)if(t>=0 && t<=now && now-t<HOUR && (hits.isEmpty() || t>=hits.peekLast()))kill(t);
    }
    /** A short rising flank and long falling flank. Nearby kills overlap instead of resetting a timer. */
    public static double pulse(double phase){
        double u=phase<.12?phase/.12:(1-phase)/.88;
        return u*u*(3-2*u);
    }
    public void update(long now){
        if(sample==now)return;
        sample=now;
        while(!hits.isEmpty() && now-hits.peekFirst()>=HOUR)hits.removeFirst();
        long period=HOUR+Math.floorMod(FrontEdge.mix(seed),HOUR);
        long at=now+Math.floorMod(seed,period);
        double phase=(at%period)/(double)period;
        long cycle=FrontEdge.mix(seed+at/period);
        double natural=(.32+.68*Math.floorMod(cycle,1001)/1000.)*pulse(phase);
        double rapid=0;
        extra=0;
        for(long t:hits){
            double hours=(now-t)/(double)HOUR;
            rapid+=Math.exp(-hours*5);
            extra+=Math.min(1,(1-hours)*6);
        }
        heat=natural+(1-natural)*(1-Math.exp(-rapid/9));
        // Background fighting is independent of how many entities a client can keep loaded.
        base=24+95*natural;
        tilt=(Math.floorMod(FrontEdge.mix(seed+7),201)-100)*.0008;
    }
    public int kills(){return hits.size();}
    public int intensity(){return (int)Math.round(100*heat);}
    public int strength(){
        return 20+(int)Math.round((FrontSector.SLOTS-20)*Math.max(0,Math.min(1,(heat-.30)/.65)));
    }
    public double rate(boolean ally){
        double rate=base*(1+(ally?tilt:-tilt));
        return ally?rate*(1-.74*extra/(extra+12))*(1-.004*morale):(rate+extra)*(1+.004*morale);
    }
    /** At baseline a defender musters five times as often. Extra losses extend its cycle;
     * relieving the attacking city reduces the allied cycle. */
    public double multiplier(boolean ally){
        double normalized=rate(ally)/base;
        // High ordinary losses lengthen both cycles slightly. Most of the change
        // comes from actual player kills, even on an already busy front.
        double pace=.94+.12*(base-24)/95;
        if(ally)return Math.max(.2,normalized*pace);
        return Math.min(2,(.2*(1-tilt)*pace+extra/48)*(1+.004*morale));
    }
    public double tankChance(){return .125+.375*Math.max(0,(heat-.30)/.70);}
}
