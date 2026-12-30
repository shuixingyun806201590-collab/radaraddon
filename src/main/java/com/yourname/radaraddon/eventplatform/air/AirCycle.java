package com.yourname.radaraddon.eventplatform.air;

/** Deadlines use saved world ticks. Missing chunks postpone physical work only. */
final class AirCycle {
    static final int REPAIR=6000, RESTOCK=1200, STAGGER=20;
    long repair, mute, refill;
    boolean retired;

    boolean armed(long now) { return !retired && repair==0 && now>=mute; }
    String state(long now) {
        return repair>0 ? "DESTROYED" : !armed(now) ? "SILENT" : "ACTIVE";
    }
    void destroy(long now) {
        if (repair==0) repair=now+REPAIR;
        mute=refill=0;
    }
    boolean due(long now) { return !retired && repair>0 && now>=repair; }
    void rebuilt() { repair=mute=refill=0; }
    void launched(long now) { if (refill==0) refill=now+RESTOCK; }
    boolean needsRound(long now,int ammo) {
        return !retired && repair==0 && ammo<AirRules.CAPACITY && refill>0 && now>=refill;
    }
    void restocked(int ammo) { refill=ammo>=AirRules.CAPACITY ? 0 : refill+RESTOCK; }
    void evade(long now,long until) {
        mute=Math.max(mute,Math.max(now+60,Math.min(now+160,until)));
    }
}
