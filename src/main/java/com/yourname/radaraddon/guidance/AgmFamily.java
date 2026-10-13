package com.yourname.radaraddon.guidance;

import net.minecraft.world.entity.Entity;

/**
 * AGM1–4 的能力以物品说明和实际 trail 为准，不按编号另写一套玩法。
 * 1/3 走 {@code Agm1trail}：普通弹道、贴海。2/4 走 {@code Agm2trail}：高抛攻顶。
 * 顶层类，制导 tick 不使用内部类型。
 */
public final class AgmFamily {

    public static final int NONE = 0;
    public static final int SEA_SKIM = 1;
    public static final int TOP_ATTACK = 2;

    private AgmFamily() {}

    public static int role(Entity missile) {
        return missile == null ? NONE : role(missile.getClass().getName());
    }

    public static int role(String name) {
        if (name == null || name.isEmpty()) return NONE;
        String n = name.toLowerCase(java.util.Locale.ROOT);
        if (marked(n, "agmmissile_4", "agmmissile_2", "agm_4", "agm_2", "agm4", "agm2", "top_attack")) {
            return TOP_ATTACK;
        }
        if (marked(n, "agmmissile_3", "agmmissile_1", "agm_3", "agm_1", "agm3", "agm1")) {
            return SEA_SKIM;
        }
        return NONE;
    }

    public static boolean topAttack(String name) {
        return role(name) == TOP_ATTACK;
    }

    public static boolean seaSkim(String name) {
        return role(name) == SEA_SKIM;
    }

    private static boolean marked(String name, String... tokens) {
        for (String token : tokens) {
            if (name.contains(token)) return true;
        }
        return false;
    }
}
