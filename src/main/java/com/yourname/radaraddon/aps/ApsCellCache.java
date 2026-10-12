package com.yourname.radaraddon.aps;

import java.util.List;

/**
 * APS VLS 扫描缓存。必须独立顶层类，禁止 {@code ApsFireControl$CacheEntry}。
 */
public record ApsCellCache(List<ApsCellStatus> cells, long atMs) {
}
