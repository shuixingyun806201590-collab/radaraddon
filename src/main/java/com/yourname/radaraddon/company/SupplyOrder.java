package com.yourname.radaraddon.company;

import com.yourname.radaraddon.campaign.DailySites;

final class SupplyOrder extends DailyScript {
    @Override void plan(MissionSpawnLedger b) {
        // The first three records also define the objective bit order in saved ledgers.
        DailySites.addFixed(b,"BASE_STORE");
        DailySites.addFixed(b,"BASE_RADAR");
        DailySites.addFixed(b,"BASE_FUEL");
        DailySites.addFixed(b,"BASE_FLAK");
    }

    @Override boolean assess(MissionSpawnLedger b, DailyMission m) {
        if(m.marks.length!=6) m.marks=new int[6];
        m.mask=0;
        for(int i=0;i<3;i++) {
            var r=b.records.get(i);
            m.marks[i*2]=(int)r.pos.x;
            m.marks[i*2+1]=(int)r.pos.z;
            if (r.dead()) m.mask|=1<<i;
        }
        m.progress="仓库"+mark(m.mask,1)+" 雷达"+mark(m.mask,2)+" 燃料"+mark(m.mask,4);
        return m.mask==7;
    }
    private static String mark(int mask,int bit) { return (mask&bit)==0?"[ ]":"[✓]"; }
}
