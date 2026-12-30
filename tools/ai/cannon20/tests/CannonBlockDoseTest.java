package com.yourname.radaraddon.cannon;

import static com.yourname.radaraddon.cannon.AircraftCannonProfile.*;
import static com.yourname.radaraddon.cannon.CannonAmmo.*;

public final class CannonBlockDoseTest {
    public static void main(String[] args) {
        for(var p:AircraftCannonProfile.values()) {
            double he=p.blockDamage(HEI,90), api=p.blockDamage(API,90), aphe=p.blockDamage(APHE,90);
            double apds=p.blockDamage(APDS,90);
            if (!(he<api && aphe>=api && apds>aphe && p.blockDamage(APDS,0)==0))
                throw new AssertionError(p);
            int shots=0;
            for(int start=0;start<20;start++) {
                int hp=90,tick=start;
                shots=0;
                while (hp>0 && shots<100) {
                    if (shots>0 && tick/20>(tick-p.interval)/20) hp=Math.min(90,hp+3);
                    hp-=api;
                    shots++;
                    tick+=p.interval;
                }
                int expected=switch(p) {case SINGLE_75->1; case SINGLE_57->3; case SINGLE_40->5; default->shots;};
                if (shots!=expected) throw new AssertionError(p+" "+shots);
            }
            if (p==SINGLE_75 && (api<94.5 || apds!=180)
                    || p==SINGLE_57 && apds!=135
                    || p==SINGLE_40 && apds!=117) throw new AssertionError(p);
            if(p.caliberMm<40) {
                boolean rotary=p==HEAVY || p==ROTARY_20;
                double ratio=p==HMG_127?.70:rotary?1.20:1.40;
                for(var ammo:new CannonAmmo[]{API,APHE,APDS}) {
                    double uncapped=p.blockDamage(ammo,900);
                    if(Math.abs(uncapped-p.direct(ammo,false)*ratio)>.501)throw new AssertionError("scale "+p);
                    double actual=p.blockDamage(ammo,90);
                    if(actual>=SINGLE_40.blockDamage(ammo,90) || actual>58 || actual>uncapped)
                        throw new AssertionError("cap "+p);
                }
            }
            System.out.printf("Iron %s H=90 HE-I %.0f AP-I %.0f APHE %.0f APDS %.0f%n",p,he,api,aphe,apds);
        }
        if (SINGLE_75.direct(API,false)!=120 || Math.abs(SINGLE_40.direct(APHE,false)-62.1)>.0001
                || Math.abs(SINGLE_57.direct(APDS,false)-105.4)>.0001) throw new AssertionError("entity");
        System.out.println("CannonBlockDoseTest PASS 20 repair offsets, unchanged direct damage");
    }
}
