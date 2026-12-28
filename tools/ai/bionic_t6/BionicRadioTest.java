package com.yourname.radaraddon.campaign.soldier;

public final class BionicRadioTest {
    public static int stress(FrontPlatoon group) {
        for(int i=0;i<5;i++){
            SoldierMob actor=group.at(i);
            if(actor!=null && actor.group().squad(actor)!=null)return actor.group().squad(actor).mind.stress.pressure();
        }
        return -1;
    }
}
