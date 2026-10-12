package com.yourname.radaraddon.aps;

import net.minecraft.core.BlockPos;

/**
 * VLS 单元扫描结果。必须独立顶层类：挂在 {@link ApsFireControl} 上的内部 record
 * 会在 ECS tick 被 Forge {@code ModuleClassLoader} CNF。
 */
public record ApsCellStatus(BlockPos pos, int readyRounds, int cooldown, boolean structOk) {
}
