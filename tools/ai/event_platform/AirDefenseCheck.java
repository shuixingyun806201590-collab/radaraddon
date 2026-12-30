package com.yourname.radaraddon.eventplatform.air;

/** Runs against the actual scheduling and team predicates with no world or network. */
public final class AirDefenseCheck {
    private static int count;
    static void check(boolean value,String note) {
        count++;
        if (!value) throw new AssertionError(note);
    }

    public static void main(String[] args) {
        String[] teams={"","red","blue","other"};
        int[] stamps={0,6131,7426,99};
        for (String a:teams) for (String b:teams) for (String pilot:teams) for (int stamp:stamps) {
            boolean enemy=(a.equals("red") && b.equals("blue")) || (a.equals("blue") && b.equals("red"));
            boolean clash=(pilot.equals("red") || pilot.equals("blue")) && !pilot.equals(b);
            boolean signed=stamp==0 || stamp==(b.equals("red")?6131:7426);
            check(AirRules.enemyRound(a,b,pilot,stamp)==(enemy && !clash && signed),"enemy round");
            check(AirRules.hostile(a,b)==enemy,"hostile");
            check(AirRules.visible(a,b)==(a.equals(b) && (a.equals("red")||a.equals("blue"))),"friendly");
        }
        check(AirRules.launchShip(11,22,33)==11,"primary launch stamp");
        check(AirRules.launchShip(0,22,33)==22,"host stamp");
        check(AirRules.launchShip(0,0,33)==33,"source stamp");
        check(AirRules.launchShip(0,0,0)==0,"unstamped");
        check(AirRules.REFRESH>=5 && AirRules.REFRESH<=10,"map rate");
        check(AirRules.CAPACITY==4 && AirRules.LONG_RANGE>AirRules.CLOSE_RANGE,"coverage");
        for (long start:new long[]{0,1,128,2147483640L,4294967297L}) {
            for (int spent=1;spent<=4;spent++) {
                var c=new AirCycle();
                int ammo=4-spent;
                for (int j=0;j<spent;j++) c.launched(start+j*25L);
                check(c.refill==start+1200,"first launch starts the clock");
                for (int j=1;j<=spent;j++) {
                    check(!c.needsRound(start+1200L*j-1,ammo),"no early refill");
                    check(c.needsRound(start+1200L*j,ammo),"refill deadline");
                    c.restocked(++ammo);
                }
                check(c.refill==0 && !c.needsRound(start+36000,4),"full");
            }
            var c=new AirCycle();
            c.launched(start);
            int carried=0;
            while (c.needsRound(start+3599,carried)) c.restocked(++carried);
            check(carried==2 && c.refill==start+3600,"catch up after unload");
            c.evade(start,start+500);
            check(!c.armed(start+159) && c.armed(start+160),"mute cap");
            c.evade(start+120,start+130);
            check(c.mute==start+180 && c.state(start+175).equals("SILENT"),"second threat");
            c.destroy(start+125);
            c.destroy(start+240);
            check(c.repair==start+6125 && c.state(start+200).equals("DESTROYED"),"one repair clock");
            check(!c.armed(start+8000) && !c.due(start+6124) && c.due(start+6125),"rebuild still required");
            check(c.refill==0 && c.mute==0,"destroy resets");
            c.rebuilt();
            check(c.armed(start+7000) && c.state(start+7000).equals("ACTIVE"),"restored");
            c.destroy(start+8000);
            c.retired=true;
            check(!c.due(start+20000) && !c.armed(start+20000),"retired");
        }
        System.out.println("AirDefenseCheck "+count+" OK");
    }
}
