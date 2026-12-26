package com.yourname.radaraddon.limb;

public final class S50CombatTest {
    private static int checks;
    private static void check(boolean value,String why) {
        if (!value) throw new AssertionError(why);
        checks++;
    }

    public static void main(String[] args) {
        for (double distance:new double[]{0,5.99,6,12,15.99,16,18,38,38.01,46}) {
            var s=new StalkerSense();
            s.s50=s.infantry=s.frontFire=s.visible=true;
            s.reach=54;
            s.targetId=131;
            s.combatRange=distance;
            s.range=Math.hypot(distance,12);
            var brain=new StalkerBrain();
            boolean grabbed=false;
            for (s.now=1;s.now<=28;s.now++) {
                brain.tick(s);
                grabbed|=brain.grab;
                if (distance<6) check(brain.retreat && !brain.grab && !brain.charge,"stomp interrupts stare");
                if (distance>=6 && distance<16) check(brain.pitch(s)<=-10 && brain.pitch(s)>=-16,"dive angle");
            }
            check(grabbed==(distance>=6 && distance<16),"footprint vs socket range at "+distance);
            if (distance>=16 && distance<=38) {
                var path=new StalkerPath();
                path.choose((x,z)->0,0,0,1,0,5,6,distance,0,brain,s,10);
                check(brain.band==StalkerBrain.KITE && path.valid && Math.abs(path.z)>.87,"lateral lane");
                if (distance<22) check(path.x<0,"step back");
                s.depression=true;
                check(brain.pitch(s)==-12,"gun feedback");
            }
            s.supporting=true;
            check(brain.pitch(s)==0,"support priority");
        }
        var s=new StalkerSense();
        s.s50=s.heavy=s.frontFire=s.visible=true;
        s.targetId=-33;
        s.range=s.combatRange=23;
        s.reach=54;
        var b=new StalkerBrain();
        for (s.now=100;s.now<120;s.now++) b.tick(s);
        check(b.state==StalkerBrain.ENGAGE && !b.grab && b.speed==0,"armour approach");
        s.lostLegs=1;
        b.tick(s);
        check(b.state==StalkerBrain.CRIPPLED,"broken leg releases");
        check(StalkerSensorRules.tactic(349.9,1000)==1,"light");
        check(StalkerSensorRules.tactic(350,1000)==2,"lower bound");
        check(StalkerSensorRules.tactic(899.9,1000)==2,"medium");
        check(StalkerSensorRules.tactic(900,1000)==3,"upper bound");
        check(StalkerSensorRules.tactic(Double.NaN,1000)==0 && StalkerSensorRules.tactic(10,0)==0,"missing mass");
        String[] parts={"ammo_magazine","main_turret","ground_ai_core","pilot_seat","limb_base","iron_block"};
        for (int i=0;i<parts.length;i++) check(StalkerSensorRules.weakPoint(parts[i])==i,parts[i]);
        System.out.println(checks+" S50 combat checks");
    }
}
