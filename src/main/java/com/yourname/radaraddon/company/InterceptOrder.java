package com.yourname.radaraddon.company;

final class InterceptOrder extends DailyScript {
    @Override void plan(MissionSpawnLedger b) {
        b.add("INTERCEPT_BOMBER",0,235,0);
        b.add("INTERCEPT_ESCORT",-135,255,80);
        b.add("INTERCEPT_ESCORT",135,265,-80);
    }

    @Override boolean assess(MissionSpawnLedger b, DailyMission m) {
        moving(b,m);
        m.progress="主机 "+b.dead("INTERCEPT_BOMBER")+"/1 · 护航 "+b.dead("INTERCEPT_ESCORT")+"/2";
        if (b.failed || !b.records.get(0).dead()) return false;
        m.cheque=m.kind.cheque + 25*b.dead("INTERCEPT_ESCORT");
        return true;
    }
}
