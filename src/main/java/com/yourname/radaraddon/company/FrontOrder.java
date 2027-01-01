package com.yourname.radaraddon.company;

final class FrontOrder extends DailyScript {
    static final int INFANTRY_TARGET = 40, ARMOR_TARGET = 3;

    @Override void plan(MissionSpawnLedger b) {
        b.add("CAS_TRENCH",-23,0,-3);
        b.add("CAS_TRENCH",23,0,-3);
        infantry(b,0,14);
        for(int i=0;i<ARMOR_TARGET;i++) b.add("CAS_TANK",(i-1)*34,0,-36);
    }

    private static void infantry(MissionSpawnLedger b,int offset,int count) {
        for(int i=offset;i<offset+count;i++) b.add("CAS_SOLDIER",(i%7-3)*6,0,17+i/7*4);
    }

    @Override boolean assess(MissionSpawnLedger b, DailyMission m) {
        int soldiers=b.dead("CAS_SOLDIER"), tanks=b.dead("CAS_TANK");
        m.progress="步兵 "+soldiers+"/"+INFANTRY_TARGET+" · 装甲 "+tanks+"/"+ARMOR_TARGET;
        if (soldiers>=INFANTRY_TARGET && tanks>=ARMOR_TARGET) return true;
        int present=0,vehicles=0;
        for (var r:b.records) if (!r.dead()) {
            if (r.role.equals("CAS_SOLDIER")) present++;
            if (r.role.equals("CAS_TANK")) vehicles++;
        }
        // Armor and trench records must not consume the infantry reinforcement budget.
        if (soldiers<INFANTRY_TARGET && present<=4) infantry(b,soldiers+present,6);
        if (tanks<ARMOR_TARGET && vehicles<=1)
            for(int i=0;i<2;i++) b.add("CAS_TANK",(i-1)*34,0,-38);
        return false;
    }
}
