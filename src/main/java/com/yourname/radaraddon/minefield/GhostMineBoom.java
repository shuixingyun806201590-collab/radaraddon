package com.yourname.radaraddon.minefield;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/** 幽灵雷起爆：走面包伤害/毒气/燃烧，世界里本来就没有地雷方块。 */
public final class GhostMineBoom {
    private GhostMineBoom() {}

    public static void detonate(ServerLevel level, GhostMine mine) {
        if (level == null || mine == null) {
            return;
        }
        BreadMineBoom.detonate(level, BlockPos.containing(mine.x, mine.y, mine.z), mine.kind);
    }
}
