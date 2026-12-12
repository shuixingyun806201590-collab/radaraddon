package com.yourname.radaraddon.campaign.soldier;

import static com.yourname.radaraddon.campaign.soldier.SoldierKind.*;

/** Campaign roster slots are separate from the existing entity/animation kinds. */
public final class MotorSquad {
    private MotorSquad() {}
    public static final int ORDER = 13;
    public static final int SIZE = 13, GROUPS = 2, LIMIT = SIZE * GROUPS;
    private static final int[] KINDS = {
        RIFLE, RPG, RPG, RPG, RPG, LMG, LMG, LMG, RIFLE, RIFLE, RIFLE, RIFLE, RIFLE
    };

    public static String role(int member) {
        if (member == 0) return "队长";
        if (member >= 8 && member <= 10) return "枪榴弹兵";
        return WORDS[KINDS[member]];
    }

    public static boolean room(int alive) {
        return alive >= 0 && alive <= LIMIT - SIZE;
    }

    static int[] roster(int alive) {
        return room(alive) ? KINDS.clone() : new int[0];
    }

    /** Compact ring search on one loaded floor. No stacking on blocked cells. */
    public static int[][] cells(SoldierGround world, int x, int y, int z) {
        int[][] result = new int[SIZE][2];
        int found = 0;
        for (int r=0;r<=4;r++) {
            for (int i=-r;i<=r;i++) for (int j=-r;j<=r;j++) {
                if (Math.max(Math.abs(i), Math.abs(j)) != r || !world.standable(x+i,y,z+j)) continue;
                result[found][0] = x+i;
                result[found++][1] = z+j;
                if (found == SIZE) return result;
            }
        }
        return null;
    }
}
