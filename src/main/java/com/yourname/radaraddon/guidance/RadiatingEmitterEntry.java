package com.yourname.radaraddon.guidance;

import net.minecraft.core.BlockPos;

/**
 * 辐射源索引条目。必须独立顶层类，禁止 {@code RadiatingEmitterIndex$Entry}。
 */
public record RadiatingEmitterEntry(BlockPos pos, long shipId, RadiatingEmitterKind kind, BlockPos rfBlock) {
    public BlockPos rf() {
        return rfBlock != null ? rfBlock : pos;
    }
}
