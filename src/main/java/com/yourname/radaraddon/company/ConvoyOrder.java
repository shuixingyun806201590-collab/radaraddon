package com.yourname.radaraddon.company;

import com.yourname.radaraddon.campaign.DailySites;

final class ConvoyOrder extends DailyScript {
    @Override void plan(MissionSpawnLedger b) {
        b.add((b.missionId.hashCode()&1)==0?"HVT_S50":"HVT_N1000",0,0,0);
        b.add("HVT_ESCORT",-34,0,24);
        b.add("HVT_ESCORT",34,0,-24);
        DailySites.addFixed(b,"ASSEMBLY");
    }

    @Override boolean assess(MissionSpawnLedger b, DailyMission m) {
        moving(b,m);
        var lead=b.records.get(0);
        m.progress=(lead.role.equals("HVT_S50")?"猎杀蛛":"重型核心")+(lead.dead()?"已毁":"在途")+" · 护卫 "+b.dead("HVT_ESCORT")+"/2";
        return lead.dead();
    }
}
