package com.yourname.radaraddon.limb;

import com.yourname.radaraddon.campaign.NukeRules;
import com.yourname.radaraddon.campaign.soldier.SoldierSide;

/** Standalone tests for the server's actual target gates and weather response. */
public final class StalkerSensorTest {
    private static int checks;

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
        checks++;
    }

    public static void main(String[] args) {
        for (boolean friendly : new boolean[]{false,true}) {
            check(StalkerSensorRules.person(friendly,true,SoldierSide.NONE,false,false,true,true) == !friendly,"player side");
            check(!StalkerSensorRules.person(friendly,true,SoldierSide.NONE,true,false,true,true),"protected player");
            check(!StalkerSensorRules.person(friendly,true,SoldierSide.NONE,false,false,false,true),"PvP disabled even when unowned");
            check(!StalkerSensorRules.person(friendly,true,SoldierSide.NONE,false,false,true,false),"owner cannot attack");
            check(!StalkerSensorRules.person(friendly,true,SoldierSide.NONE,false,true,true,true),"boss-tagged player");
            check(!StalkerSensorRules.person(friendly,false,SoldierSide.NONE,false,false,true,true),"unregistered bystander");
            int opponent = friendly ? SoldierSide.ENEMY : SoldierSide.FRIENDLY;
            check(StalkerSensorRules.person(friendly,false,opponent,false,false,false,false),"enemy infantry even with PvP off");
            check(!StalkerSensorRules.person(friendly,false,opponent,true,false,true,true),"protected infantry");
            check(!StalkerSensorRules.person(friendly,false,opponent,false,true,true,true),"boss-tagged infantry");
            check(!StalkerSensorRules.person(friendly,false,1-opponent,false,false,true,true),"allied infantry");
            int tank = friendly ? -1 : 1;
            check(StalkerSensorRules.armor(friendly,tank,false,false),"opposing tank");
            check(!StalkerSensorRules.armor(friendly,tank,false,true),"IFF veto");
            check(!StalkerSensorRules.armor(friendly,-tank,false,false),"our tank");
            check(!StalkerSensorRules.armor(friendly,0,false,false),"unknown empty vehicle");
            check(StalkerSensorRules.armor(friendly,0,true,false)==!friendly,"verified occupied hull");
        }
        check(StalkerSensorRules.clear(true,true,0,0),"clear pedestrian");
        check(!StalkerSensorRules.clear(false,true,0,0),"unloaded terrain");
        check(!StalkerSensorRules.clear(true,false,0,0),"wall before pedestrian");
        check(!StalkerSensorRules.clear(true,false,101,0),"hull before pedestrian");
        check(!StalkerSensorRules.clear(false,false,101,101),"unloaded shipyard");
        check(!StalkerSensorRules.clear(true,false,0,101),"wall before tank");
        check(!StalkerSensorRules.clear(true,false,100,101),"hull before tank");
        check(!StalkerSensorRules.clear(true,true,0,101),"empty ship box");
        check(StalkerSensorRules.clear(true,false,101,101),"target hull");
        double clear = StalkerSensorRules.vision(0,0,0), rain = StalkerSensorRules.vision(1,0,0);
        double storm = StalkerSensorRules.vision(1,1,0);
        check(clear>rain && rain>storm && storm>=14 && storm<=32,"storm visibility");
        check(StalkerSensorRules.vision(0,0,1)==storm,"haze visibility");
        check(StalkerSensorRules.vision(Double.NaN,Double.NaN,Double.NaN)==clear,"nonfinite weather");
        check(StalkerSensorRules.fallout(0,0,600,NukeRules.DURATION)==1,"center");
        check(StalkerSensorRules.fallout(300,0,600,NukeRules.FADE/2)==.25,"radial/temporal falloff");
        check(StalkerSensorRules.fallout(600,0,600,NukeRules.DURATION)==0,"outside");
        check(StalkerSensorRules.fallout(0,0,600,0)==0,"expired tactical exclusion");
        check(StalkerSensorRules.priority(216*216,true,false)<StalkerSensorRules.priority(0,false,true),"distant marked before shaken");
        check(StalkerSensorRules.priority(216*216,false,true)<0,"distant shaken before ordinary");
        check(StalkerSensorRules.priority(72*72,true,false)<StalkerSensorRules.priority(0,false,true),"marked before shaken");
        check(StalkerSensorRules.priority(72*72,false,true)<StalkerSensorRules.priority(0,false,false),"shaken before ordinary");
        for (int n=1;n<=24;n++) for (int cursor=0;cursor<n;cursor++) for (boolean priority:new boolean[]{false,true}) {
            int mask=0;
            for (int probe=0;probe<n;probe++) {
                int index=StalkerSensorRules.gunIndex(cursor,probe,n,priority);
                check(index>=0 && index<n && (mask&(1<<index))==0,"bounded unique gun candidates");
                if (probe==0) check(index==(priority?0:cursor),"prefers mark without starving other sectors");
                mask|=1<<index;
            }
        }
        System.out.println(checks+" Stalker target, LOS and weather checks passed");
    }
}
