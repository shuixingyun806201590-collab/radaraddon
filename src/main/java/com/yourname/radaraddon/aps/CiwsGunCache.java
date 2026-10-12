package com.yourname.radaraddon.aps;

import net.minecraft.core.BlockPos;

import java.util.List;

/**
 * 近防炮扫描缓存。必须独立顶层类，禁止 {@code CiwsGunControl$CacheEntry}。
 */
public record CiwsGunCache(List<BlockPos> guns, long atMs) {
}
