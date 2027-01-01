package com.yourname.radaraddon.company;

import com.yourname.radaraddon.campaign.DailySites;

final class SuppressionOrder extends DailyScript {
    @Override void plan(MissionSpawnLedger b) {
        DailySites.addFixed(b,"PAC_RADAR");
        DailySites.addFixed(b,"PAC_LAUNCHER");
        DailySites.addFixed(b,"PAC_INTERCEPTOR");
        DailySites.addFixed(b,"PAC_COMMAND");
        DailySites.addFixed(b,"PAC_FLAK");
    }

    @Override boolean assess(MissionSpawnLedger b, DailyMission m) {
        boolean down=b.dead("PAC_RADAR")==1;
        int hits=b.dead("PAC_");
        m.progress=(down?"雷达已毁":"雷达存活")+" · 摧毁 "+hits+"/3";
        return down && hits>=3;
    }
}
