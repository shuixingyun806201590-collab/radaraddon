package com.yourname.radaraddon.campaign.soldier;

/** Uniform variant is independent of the original roster and its equipment kind. Save by name. */
public final class SoldierOutfit {
    public static final int LINE=0, MOUNTAIN=1, ASSAULT=2, SPECIAL=3, AIRBORNE=4;
    private static final String[] IDS={"grove","march","frost","ridge","clay","moss","echo","dusk","cloud","drift"};
    public static final int COUNT=IDS.length;

    private SoldierOutfit() {}

    public static int valid(int id) { return id>=0 && id<COUNT ? id : LINE; }
    public static String name(int id) { return IDS[valid(id)]; }
    public static int find(String name) {
        for(int i=0;i<COUNT;i++) if(IDS[i].equals(name)) return i;
        return -1;
    }
    public static int select(int kind, boolean marked, int member, boolean airborne, boolean mechanized, int seed) {
        if(marked) return 0;
        int category;
        if(airborne) category=AIRBORNE;
        else if(kind==SoldierKind.SNIPER) category=MOUNTAIN;
        else if(kind!=SoldierKind.RIFLE) category=LINE;
        else if(mechanized) category=MechanizedSquad.hasProp(member)?ASSAULT:LINE;
        else category=switch(member){
            case 1 -> ASSAULT;
            case 2 -> SPECIAL;
            case 3 -> MOUNTAIN;
            default -> LINE;
        };
        return category*2+(seed&1);
    }
    public static boolean mobile(int id) {
        int category=valid(id)/2;
        return category==ASSAULT || category==SPECIAL;
    }
}
