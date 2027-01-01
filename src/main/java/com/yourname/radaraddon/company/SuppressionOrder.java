package com.yourname.radaraddon.company;

final class SuppressionOrder extends DailyScript {
    @Override void plan(MissionSpawnLedger b) {
        b.add("PAC_RADAR",0,0,0);
        b.add("PAC_LAUNCHER",-26,0,-18);
        b.add("PAC_INTERCEPTOR",26,0,-18);
        b.add("PAC_COMMAND",-24,0,18);
        b.add("PAC_FLAK",24,0,18);
    }

    @Override boolean assess(MissionSpawnLedger b, DailyMission m) {
        boolean down=b.dead("PAC_RADAR")==1;
        int hits=b.dead("PAC_");
        m.progress=(down?"雷达已毁":"雷达存活")+" · 摧毁 "+hits+"/3";
        return down && hits>=3;
    }
}
