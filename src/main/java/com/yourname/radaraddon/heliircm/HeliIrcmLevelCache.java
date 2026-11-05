package com.yourname.radaraddon.heliircm;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;

/** Only local block positions survive between queries in the same server tick. */
final class HeliIrcmLevelCache {
    long tick = Long.MIN_VALUE;
    final Map<Long, List<BlockPos>> positions = new HashMap<>();
}
