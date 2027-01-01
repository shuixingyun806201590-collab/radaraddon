package com.yourname.radaraddon.campaign.soldier;

/** Both lines use the same fixed posts. A replacement inherits its predecessor's slot. */
record TrenchRole(SquadTemplate template, int kind, boolean equipped) {
    static TrenchRole at(int section, int member) {
        SquadTemplate template = switch (section) {
            case 1, 10 -> SquadTemplate.HEAVY;
            case 2 -> SquadTemplate.ANTI_AIR;
            case 3, 9 -> SquadTemplate.ANTI_TANK;
            case 4, 11 -> SquadTemplate.MARKSMAN;
            case 5, 12 -> SquadTemplate.BREACH;
            case 6 -> SquadTemplate.TOW;
            case 8 -> SquadTemplate.DISTANCE;
            default -> SquadTemplate.INFANTRY;
        };
        int[] roles = template.roster(0);
        boolean valid = member >= 0 && member < roles.length;
        return new TrenchRole(template, valid ? roles[member] : SoldierKind.RIFLE, valid);
    }

    String label(int member) {
        String role = member == 0 ? "班长" : switch (equipped ? template.equipment(member) : 0) {
            case 4 -> "反装甲架设手";
            case 5 -> "重机枪手";
            default -> SoldierKind.WORDS[kind];
        };
        return template.title + " · " + role;
    }
}
