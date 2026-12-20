package com.yourname.radaraddon.campaign.soldier;

import static com.yourname.radaraddon.campaign.soldier.SoldierKind.*;

/** Fixed lineups. Member 0 is the leader; order 0 remains the legacy mixed roster. */
public enum SquadTemplate {
    MOTORIZED(MotorSquad.ORDER, 1, "motorized", "摩托化"),
    MECHANIZED(MechanizedSquad.ORDER, 2, "mechanized", "近卫坦克师"),
    INFANTRY(15, 3, "infantry", "普通步兵班", RIFLE, RIFLE, RIFLE, RIFLE, RIFLE),
    ANTI_AIR(16, 4, "aa", "防空步兵班", RIFLE, VERBA, RIFLE, RIFLE, RIFLE),
    ANTI_TANK(17, 5, "at", "反坦克步兵班", RIFLE, RPG, RPG, RIFLE, RIFLE),
    MARKSMAN(18,6,"marksman","狙击班",RIFLE,SNIPER,SNIPER),
    BREACH(19,7,"breach","突击班",RIFLE,RIFLE,RIFLE,RIFLE,RIFLE),
    DISTANCE(20,8,"distance","远射班",RIFLE,RIFLE,RIFLE,RIFLE,RIFLE),
    TOW(21,9,"tow","反装甲架设班",RIFLE,RPG,RIFLE,RIFLE),
    HEAVY(22,10,"heavy","重机枪班",RIFLE,LMG,LMG,RIFLE);

    public static SquadTemplate common(int index){return ALL[2+Math.floorMod(index,ALL.length-2)];}
    public int equipment(int index){
        return switch(this){
            case BREACH -> index%2==0?1:2;
            case DISTANCE -> 3;
            case TOW -> index==1?4:0;
            case HEAVY -> index==1||index==2?5:0;
            default -> 0;
        };
    }

    private static final SquadTemplate[] ALL = values();
    public final int order, testOffset;
    public final String command, title;
    private final int[] members;

    SquadTemplate(int order, int testOffset, String command, String title, int... members) {
        this.order = order;
        this.testOffset = testOffset;
        this.command = command;
        this.title = title;
        this.members = members;
    }

    public static SquadTemplate forOrder(int order) {
        if (order == 0) return null;
        for (var t : ALL) if (t.order == order) return t;
        return null;
    }

    static boolean testOffset(int offset) {
        if (offset <= 0 || offset > ALL.length) return false;
        for (var t : ALL) if (t.testOffset == offset) return true;
        return false;
    }

    /** Keep the city specialty first, then fill with complete common squads. */
    public static SquadTemplate landing(boolean motor,int town,int index){
        boolean aa=(town&1)==0;
        return switch(index){
            case 0 -> motor?MOTORIZED:MECHANIZED;
            case 1 -> INFANTRY;
            case 2 -> aa?ANTI_AIR:ANTI_TANK;
            case 3 -> motor?null:aa?ANTI_TANK:ANTI_AIR;
            default -> null;
        };
    }

    public int[] roster(int alive) {
        if (this == MOTORIZED) return MotorSquad.roster(alive);
        if (this == MECHANIZED) return MechanizedSquad.roster(alive);
        return alive >= 0 && alive <= SoldierSquads.CAP-members.length ? members.clone() : new int[0];
    }

    public String label(int slot, int role) {
        if (this == MOTORIZED) return MotorSquad.label(slot, role);
        if (this == MECHANIZED) return MechanizedSquad.label(slot);
        if (slot == 0) return "队长";
        if(equipment(slot)==4)return "TOW 操作手";
        if(equipment(slot)==5)return "重机枪手";
        return switch (role) {
            case SNIPER -> "狙击手";
            case LMG -> "机枪手";
            case VERBA -> "单兵防空步兵";
            case RPG -> "RPG步兵";
            default -> "步枪手";
        };
    }
}
