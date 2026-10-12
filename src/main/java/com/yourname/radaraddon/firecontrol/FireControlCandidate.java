package com.yourname.radaraddon.firecontrol;

import net.minecraft.core.BlockPos;

/** 附近雷达候选。必须独立顶层类，禁止 {@code FireControlTarget$Candidate}。 */
public final class FireControlCandidate {
    public final long lockId;
    public final BlockPos radarPos;
    public final double dist;

    public FireControlCandidate(long lockId, BlockPos radarPos, double dist) {
        this.lockId = lockId;
        this.radarPos = radarPos;
        this.dist = dist;
    }
}
