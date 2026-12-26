package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.limb.core.CoreGround;
import com.yourname.radaraddon.limb.core.S50Flight;

/** Production terrain search, occupancy vetoes and immutable controller inputs, without a game. */
public final class StalkerLeapTest {
    private static int checks;
    private static final double[] PADS={-10,-8,-10,8,10,-8,10,8};
    private static final CoreGround FLAT=(x,z)->64;

    private static void check(boolean ok,String message) {
        if (!ok) throw new AssertionError(message);
        checks++;
    }

    private static StalkerLanding find(CoreGround ground,int feet,double reach) {
        return StalkerLanding.find(ground,PADS,feet,0,0,50,64,0,reach,spot->true);
    }

    public static void main(String[] args) {
        check(S50Flight.height(0)==16 && S50Flight.height(20)==29 && S50Flight.height(50)==48.5,"scaled apex");
        check(Math.abs(S50Flight.height(98)-79.7)<1e-6 && S50Flight.height(120)==80,"bounded height");
        check(S50Flight.GRAVITY>=.28 && S50Flight.GRAVITY<=.38,"glide gravity");
        var flight=S50Flight.start(40,71,50,41,75,0);
        check(flight.apex()==123.5 && !flight.glide(),"higher destination");
        check(S50Flight.start(40,75,50,41,71,0).apex()==123.5,"higher launch");
        check(S50Flight.start(40,72.5,75,50,41,71,0).apex()==123.5,"compressed launch");
        check(!flight.valid(39.95) && flight.valid(40) && !flight.valid(40+S50Flight.TIMEOUT),"stale packets");
        var diverted=flight.descend(43,67,4);
        check(diverted.glide() && diverted.arrival()==flight.arrival() && diverted.start()==flight.start(),"diversion cannot restart motor");
        check(!flight.descend(Double.NaN,0,0).valid(41),"reject invalid guidance");
        var pad=find(FLAT,4,132);
        check(pad!=null && Math.hypot(pad.x()-50,pad.z())==9 && pad.y()==64,"open landing");
        check(find(FLAT,3,132)!=null && find(FLAT,2,132)==null,"three working legs required");
        check(find(FLAT,4,4)==null && find(FLAT,4,Double.NaN)==null,"bounded steering");
        check(find((x,z)->Double.NaN,4,132)==null,"unloaded pad");
        check(find((x,z)->78,4,132)==null,"do not snap to upper roof");
        check(find((x,z)->x>=50?66:60,4,132)==null,"cliff");
        check(!pad.clear((x,z)->x==40 && z==0 ? Double.NaN : 64,PADS,4),"unloaded hull column");
        check(!pad.clear((x,z)->x==40 && z==0 ? 70 : 64,PADS,4),"ceiling");
        CoreGround water=new CoreGround() {
            public double top(int x,int z) { return 64; }
            public boolean solid(int x,int y,int z) { return false; }
        };
        check(find(water,4,132)==null,"liquid or weak floor");
        var other=StalkerLanding.find(FLAT,PADS,4,0,0,50,64,0,132,s->s.x()>50);
        check(other!=null && other.x()>50 && Math.hypot(other.x()-50,other.z())<=12,"shift around parked ship");
        check(pad.corridor(FLAT,0,64,0,48.5),"clear route");
        check(!pad.corridor((x,z)->x==22?Double.NaN:64,0,64,0,48.5),"unloaded route");
        check(!pad.corridor((x,z)->x==22?161:64,0,64,0,48.5),"blocked route");
        check(!new StalkerLanding(41,64,41).corridor((x,z)->x==20 && z==21?160:64,0,64,0,48.5),"diagonal post");
        check(new StalkerLanding(89,84,0).corridor((x,z)->x>=47?84:64,0,64,0,79.7),"raised destination");
        check(new StalkerLanding(89,46,0).corridor((x,z)->x>=47?46:64,0,64,0,79.7),"lower destination");
        check(StalkerLanding.divert(FLAT,PADS,4,27,70,2,8,s->s.x()>30)!=null,"emergency pad");
        check(StalkerLanding.divert(water,PADS,4,27,70,2,8,s->true)==null,"no unverified emergency floor");
        System.out.println(checks+" S50 flight and landing checks passed");
    }
}
