package com.yourname.radaraddon.campaign.soldier;

import java.util.Arrays;

/** One six-member group per order. A cosmetic kit is not a new combat role. */
public final class MechanizedSquad {
    public static final int ORDER=14, SIZE=SoldierSquads.MAX, LIMIT=SoldierSquads.CAP;
    private MechanizedSquad() {}

    public static int[] roster(int alive) {
        if (alive<0 || alive>LIMIT-SIZE) return new int[0];
        int[] roles=new int[SIZE];
        Arrays.fill(roles,SoldierKind.RIFLE);
        return roles;
    }

    public static boolean hasProp(int member) { return member>=1 && member<=4; }
    public static String label(int member) {
        return member==0 ? "班长" : hasProp(member) ? "步枪兵 · 携带手雷" : "步枪兵";
    }
}
