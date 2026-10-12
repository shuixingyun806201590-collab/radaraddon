package com.yourname.radaraddon.network;

import net.minecraft.core.BlockPos;

/**
 * 机载 FCR 武器臂快照。必须独立顶层类：挂在数据包上的内部 record
 * 会在解码时被 Forge {@code ModuleClassLoader} CNF。
 */
public record AirborneFcrArmSnap(BlockPos pos, byte kind, float bearing, float dist) {
}
