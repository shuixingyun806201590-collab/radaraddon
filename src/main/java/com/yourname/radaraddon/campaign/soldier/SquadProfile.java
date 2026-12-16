package com.yourname.radaraddon.campaign.soldier;

/** Pacing only. All profiles share the same movement and simulation budgets. */
public enum SquadProfile {
    BALANCED("均衡",4,14,20,8),
    DECISIVE("果断",1,4,10,6),
    CAUTIOUS("谨慎",8,20,35,10),
    COOPERATIVE("协作",5,30,22,12);

    public final String label;
    public final int prepare,waitTicks,keepTicks,assistRange;
    SquadProfile(String label,int prepare,int waitTicks,int keepTicks,int assistRange){
        this.label=label;this.prepare=prepare;this.waitTicks=waitTicks;
        this.keepTicks=keepTicks;this.assistRange=assistRange;
    }
    public static SquadProfile seeded(java.util.UUID id){
        return values()[Math.floorMod(id.hashCode(),values().length)];
    }
}
