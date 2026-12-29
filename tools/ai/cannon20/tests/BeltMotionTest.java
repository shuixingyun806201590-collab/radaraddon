package com.yourname.radaraddon.cannon;

import java.util.Arrays;
import static com.yourname.radaraddon.cannon.AircraftCannonProfile.*;
import static com.yourname.radaraddon.cannon.CannonAmmo.*;

public final class BeltMotionTest {
    private static int checks;
    private static void ok(boolean value) {
        ++checks;
        if (!value) throw new AssertionError("belt check " + checks);
    }
    private static void near(double actual, double expected) { ok(Math.abs(actual-expected)<1e-5); }

    private static void movement(AircraftCannonProfile profile) {
        CannonMagazine belt = new CannonMagazine(profile);
        BeltMotion motion = new BeltMotion(belt, profile.volley);
        belt.restore(0, null);
        for (CannonAmmo type : new CannonAmmo[]{HEI,APHE,API,APDS,VT,API,APHE,HEI,API,APDS,HEI,APHE})
            if (profile.accepts(type)) ok(belt.refill(type,1)==1);
        byte[] order=belt.snapshot();
        ok(belt.at(-1)==null && belt.at(Integer.MAX_VALUE)==null && belt.at(order.length)==null);
        for (int i=0;i<order.length;i++) ok(motion.round(0,i)==CannonAmmo.decode(order[i]));
        double previous=0;
        int fired=0;
        int events = (order.length+profile.volley-1)/profile.volley;
        for (int tick=0;tick<=events+1;tick++) {
            if (tick<events) {
                int n=Math.min(profile.volley,order.length-fired);
                motion.fire(tick,n);
                fired+=n;
                ok(belt.rounds()==order.length-fired);
            }
            int hidden=Math.min(order.length,Math.max(0,tick-1)*profile.volley);
            for (int frame=0;frame<16;frame++) {
                float partial=frame/16f;
                float phase=motion.advance(tick,partial);
                double position=hidden+phase;
                ok(phase>=0 && position+1e-6>=previous && position<=fired+1e-6);
                if(tick>0 && tick<events-1) near(position,(tick-.5+partial)*profile.volley);
                ok(Math.abs(motion.quiver(tick,partial))<=.025);
                previous=position;
                for (int i=0;i<order.length-hidden;i++)
                    ok(motion.round(tick,i)==CannonAmmo.decode(order[hidden+i]));
                ok(motion.round(tick,order.length-hidden)==null);
            }
        }
        near(previous,order.length);
        near(motion.advance(100,.6f),0);
        ok(motion.round(100,0)==null && motion.round(100,-1)==null);
        near(motion.quiver(100,0),0);
        // Ring wrap, with new rounds deliberately differing from the factory belt.
        belt.restore(profile.capacity,null);
        for(int i=0;i<11;i++) belt.consume();
        belt.refill(APHE,11);
        for(int i=profile.capacity-11;i<profile.capacity;i++) ok(belt.at(i)==APHE);
        ok(belt.matches(profile.capacity,belt.snapshot()));
        ok(!belt.matches(profile.capacity,new byte[profile.capacity]));
    }

    public static void main(String[] args) {
        for(AircraftCannonProfile p:AircraftCannonProfile.values()) movement(p);
        CannonMagazine belt=new CannonMagazine(SINGLE_40);
        BeltMotion motion=new BeltMotion(belt,1);
        byte[] mixed={HEI.code,API.code,VT.code};
        motion.snapshot(1,100,0,3,mixed);
        motion.fire(10,0);
        motion.fire(10,2);
        ok(belt.rounds()==3);
        motion.fire(10,1);
        near(motion.advance(10,0),0);
        near(motion.advance(10,.5f),.125);
        near(motion.advance(11,0),.5);
        // Trigger release/update cannot cut off a moving cartridge.
        motion.snapshot(11,101,0,2,new byte[]{API.code,VT.code});
        near(motion.advance(11,.5f),.875);
        ok(motion.round(11,0)==HEI && motion.round(11,2)==VT);
        near(motion.advance(11,1),0);
        ok(motion.round(11,0)==API && motion.round(11,1)==VT);
        near(motion.advance(12,0),0);
        ok(motion.round(12,0)==API && motion.round(12,1)==VT && motion.round(12,2)==null);
        motion.snapshot(12,99,0,3,mixed);
        ok(belt.rounds()==2);
        // A refill/initial packet already accounting for an event still in the server queue.
        motion.snapshot(13,102,1,3,mixed);
        motion.fire(14,1);
        ok(Arrays.equals(belt.snapshot(),mixed));
        motion.fire(15,1);
        ok(belt.rounds()==2 && belt.next()==API);
        motion.snapshot(15,102,1,3,mixed);
        ok(belt.rounds()==2);
        motion.snapshot(15,103,0,0,new byte[0]);
        near(motion.advance(15,.5f),0);
        ok(motion.round(15,0)==null);
        motion.snapshot(16,104,1,3,mixed);
        motion.fire(26,1);
        ok(belt.rounds()==2);
        near(motion.advance(26,Float.NaN),0);
        near(motion.advance(1,0),0);
        ok(motion.round(1,0)==API);
        System.out.println("BeltMotion OK: "+checks+" checks, "+AircraftCannonProfile.values().length+" profiles");
    }
}
