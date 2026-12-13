package com.yourname.radaraddon.campaign.soldier;

import static com.yourname.radaraddon.campaign.soldier.SoldierKind.*;

/** Fixed lineups. Member 0 is the leader; order 0 remains the legacy mixed roster. */
public enum SquadTemplate {
    MOTORIZED(MotorSquad.ORDER, 1, "motorized", "摩托化"),
    MECHANIZED(MechanizedSquad.ORDER, 2, "mechanized", "近卫坦克师"),
    INFANTRY(15, 3, "infantry", "普通步兵班", RIFLE, RIFLE, RIFLE, RIFLE, LMG),
    ANTI_AIR(16, 4, "aa", "防空步兵班", RIFLE, VERBA, RIFLE, RIFLE),
    ANTI_TANK(17, 5, "at", "反坦克步兵班", RIFLE, RPG, RPG, RIFLE);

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
        return switch (role) {
            case LMG -> "机枪手";
            case VERBA -> "单兵防空步兵";
            case RPG -> "RPG步兵";
            default -> "步枪手";
        };
    }
}
