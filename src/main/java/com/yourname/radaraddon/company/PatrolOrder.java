package com.yourname.radaraddon.company;

final class PatrolOrder extends DailyScript {
    @Override void plan(MissionSpawnLedger b) {
        b.add("CAP_FIGHTER",-140,225,60);
        b.add("CAP_FIGHTER",140,250,-60);
    }

    @Override boolean assess(MissionSpawnLedger b, DailyMission m) {
        int kills=b.dead("CAP_");
        if (kills>1 && b.records.size()==2) {
            b.add("CAP_FIGHTER",180,235,120);
            b.add("CAP_FIGHTER",-180,275,-120);
        }
        m.progress="第 "+(b.records.size()==2?1:2)+" 波 · 击落 "+kills+"/3";
        return kills>=3;
    }
}
