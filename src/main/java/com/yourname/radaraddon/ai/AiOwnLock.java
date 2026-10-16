package com.yourname.radaraddon.ai;

import net.minecraft.core.BlockPos;

/** 附近一台火控雷达当前锁的那艘船。不是辐射源列表。 */
public record AiOwnLock(BlockPos radarPos, long lockedShipId) {
}
