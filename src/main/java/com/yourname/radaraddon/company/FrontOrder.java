package com.yourname.radaraddon.company;

final class FrontOrder extends DailyScript {
    @Override void plan(MissionSpawnLedger b) {
        b.add("CAS_TRENCH",-17,0,0);
        b.add("CAS_TRENCH",17,0,0);
        wave(b,0,14,3);
    }

    private static void wave(MissionSpawnLedger b,int wave,int soldiers,int armor) {
        for(int i=0;i<soldiers;i++) b.add("CAS_SOLDIER", (i%7-3)*6,0, 8+i/7*4+wave*7);
        for(int i=0;i<armor;i++) b.add("CAS_TANK",(i-1)*34,0, -26-wave*12);
    }

    @Override boolean assess(MissionSpawnLedger b, DailyMission m) {
        int soldiers=b.dead("CAS_SOLDIER"), tanks=b.dead("CAS_TANK");
        m.progress="步兵 "+soldiers+"/12 · 装甲 "+tanks+"/3";
        if (soldiers>=12 && tanks>=3) return true;
        int present=0,vehicles=0;
        for (var r:b.records) if (!r.dead()) {
            if (r.role.equals("CAS_SOLDIER")) present++;
            if (r.role.equals("CAS_TANK")) vehicles++;
        }
        if ((soldiers<12 && present<=4 || tanks<3 && vehicles<=1) && b.records.size()<45)
            wave(b,1,soldiers<12 && present<=4?6:0,tanks<3 && vehicles<=1?2:0);
        return false;
    }
}
