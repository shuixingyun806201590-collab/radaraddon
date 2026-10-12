package com.yourname.radaraddon.client;

import net.minecraft.core.BlockPos;

/** 退出潜望后供墙屏短期复用的相对镜头状态；顶层类型避免逐帧路径加载内部类。 */
public final class PeriscopeFeedPoseCache {
    public final BlockPos pos;
    public final float yawOffset;
    public final float pitchOffset;
    public final float mast;
    public final float fovMul;
    public final long ms;

    public PeriscopeFeedPoseCache(BlockPos pos, float yawOffset, float pitchOffset,
                                  float mast, float fovMul, long ms) {
        this.pos = pos.immutable();
        this.yawOffset = yawOffset;
        this.pitchOffset = pitchOffset;
        this.mast = mast;
        this.fovMul = fovMul;
        this.ms = ms;
    }
}
