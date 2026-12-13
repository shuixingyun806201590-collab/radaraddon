package com.yourname.radaraddon.campaign.soldier;

import static com.yourname.radaraddon.campaign.soldier.SoldierKind.*;

/** Campaign roster slots are separate from the existing entity/animation kinds. */
public final class MotorSquad {
    private MotorSquad() {}
    public static final int ORDER = 13;
    public static final int SIZE = 13, GROUPS = 2, LIMIT = SIZE * GROUPS;
    // Role IDs travel on the vanilla entity data byte. Animation and behaviour
    // use a separate, bounded SoldierKind index for the shared rifle rig.
    public static final int GRENADIER = 32;
    private static final int[] ROLES = {
        RIFLE, RPG, RPG, RPG, RPG, LMG, LMG, LMG, GRENADIER, GRENADIER, GRENADIER, RIFLE, RIFLE
    };

    public static String role(int member) {
        return label(member,ROLES[member]);
    }

    public static int baseKind(int role) {
        return role==GRENADIER ? RIFLE : SoldierKind.clamp(role);
    }

    public static String label(int member,int role) {
        if (role==GRENADIER) return "枪榴弹兵";
        if (member==0) return "队长";
        return WORDS[baseKind(role)];
    }

    public static boolean room(int alive) {
        return alive >= 0 && alive <= LIMIT - SIZE;
    }

    public static int[] roster(int alive) {
        return room(alive) ? ROLES.clone() : new int[0];
    }

    /** Compact ring search on one loaded floor. No stacking on blocked cells. */
    public static int[][] cells(SoldierGround world, int x, int y, int z) {
        return cells(world,x,y,z,SIZE);
    }

    static int[][] cells(SoldierGround world, int x, int y, int z, int count) {
        int[][] result = new int[count][2];
        int found = 0;
        for (int r=0;r<=4;r++) {
            for (int i=-r;i<=r;i++) for (int j=-r;j<=r;j++) {
                if (Math.max(Math.abs(i), Math.abs(j)) != r || !world.standable(x+i,y,z+j)) continue;
                result[found][0] = x+i;
                result[found++][1] = z+j;
                if (found == count) return result;
            }
        }
        return null;
    }
}
