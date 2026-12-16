package com.yourname.radaraddon.dhground.client;

import com.yourname.radaraddon.dhground.DhGroundObjectFlightScan;
import static com.yourname.radaraddon.dhground.DhGroundObjectChunk.key;

/** Simulated empty repository and a partially populated flight corridor. */
public class SupplyChecks {
    static int misses(boolean limited) {
        var route = new DhGroundObjectFlightScan();
        route.position(-24,-32,false); route.position(-32,-32,true);
        var s=new DhGroundObjectSupply();
        var a=new DhGroundObjectApproach();
        int issued=0;
        for(int i=0;i<256;i++){
            long t=100+4*i;
            s.fullResult(false);
            a.remember(key(-5,-1),65535,t-10);
            if(!limited||s.retry(a.backingOff())) {
                if(a.take(route,2,t,200)!=DhGroundObjectApproach.NONE) {a.result(false); issued++;}
            }
        }
        s.fullResult(true);
        assert s.retry(true);
        return issued;
    }
    public static void main(String[] args) {
        var s=new DhGroundObjectSupply();
        var f=new DhGroundObjectFlightScan();
        f.position(-24,-32,false); f.position(-32,-32,true);
        long nose=key(-6,-1), flank=key(-6,-2), rear=key(4,-1);
        s.observe(nose,0,10);
        assert s.empty(nose,25) && !s.empty(nose,26);
        s.observe(nose,0x8001,30); s.observe(flank,64,30); s.observe(rear,4,30);
        assert !s.empty(nose,30) && s.choose(f,-32,-32,31)==nose && s.mask(nose)==0x8001;
        assert s.choose(f,-32,-32,32)==flank && s.choose(f,-32,-32,33)==s.NONE;
        f.position(-17,-32,true);
        assert s.choose(f,-17,-32,34)==rear;
        for(int i=0;i<8;i++) s.fullResult(false);
        assert s.pause(false,100_000_000) && !s.pause(false,200_000_000) && !s.pause(true,0);
        s.observe(nose,0,40); s.clear();
        assert !s.empty(nose,40) && !s.pause(false,0) && s.choose(f,-17,-32,40)==s.NONE;
        int old=misses(false), after=misses(true);
        assert after<old;
        System.out.println("PASS evidence, expiry, negative coordinates, turn, idle, clear; persistent unproductive retries "+old+" -> "+after);
    }
}
