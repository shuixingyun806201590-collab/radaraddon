package com.yourname.radaraddon.combat;

import com.yourname.radaraddon.fleet.FleetRound;

public final class IffRulesCheck {
    static int count;
    static void check(boolean ok, String id) {
        if (!ok) throw new AssertionError(id);
        count++;
    }

    public static void main(String[] args) {
        check(StationIff.covers(32*32,false),"ordinary32");
        check(!StationIff.covers(33*33,false),"ordinary33");
        check(StationIff.covers(48*48,true),"ew48");
        check(StationIff.covers(64*64,true),"ew64");
        check(!StationIff.covers(65*65,true),"ew65");
        check(!MunitionIffRule.sameCode(0,0),"unset");
        check(MunitionIffRule.ownCode(5,19,23,37)==19,"ship priority");
        check(MunitionIffRule.ownCode(0,0,23,37)==23,"block priority");
        check(MunitionIffRule.ownCode(0,0,0,37)==37,"ground inheritance");
        for(int i=0;i<6;i++){
            var f=new MunitionIffFacts();
            f.ownCode=37;
            switch(i) {
                case 0 -> f.stampCode=37;
                case 1 -> f.launchCode=37;
                case 2 -> f.hostCode=37;
                case 3 -> f.fromCode=37;
                case 4 -> f.playerShipCode=37;
                case 5 -> f.areaCode=37;
            }
            check(MunitionIffRule.friendly(f),"PAC friend "+i);
            f.ownCode=17;
            check(!MunitionIffRule.friendly(f),"PAC hostile "+i);
        }
        var a=new MunitionIffFacts();
        a.ownShipId=411;
        a.launcherAlly=true;
        check(MunitionIffRule.friendly(a),"TAOV ally missile");
        check(new TargetIff(411,0).friendly(null,411),"own hull");
        for(var round:FleetRound.values()) {
            String r=round.name();
            boolean expected=java.util.Set.of("AIR_MEDIUM_ANTISHIP","HARPOON","ONIKS","TERMIT","KH35U","KH32").contains(r);
            check(NavalTargets.antiShip(round)==expected,r);
        }
        check(!NavalTargets.antiShip(null),"generic modular ARH");
        check(!NavalTargets.waterline(72,83,63),"air");
        check(!NavalTargets.waterline(33,49,63),"submerged");
        check(NavalTargets.waterline(51,85,63),"waterline");
        for(int side=0;side<=4;side++){
            check(!NavalTargets.enoughWater(false,side),"dry centre "+side);
            check(NavalTargets.enoughWater(true,side)==(side>=2),"pier "+side);
        }
        System.out.println("IffRulesCheck "+count+" OK");
    }
}
