package com.yourname.radaraddon.radar;

import net.minecraft.core.BlockPos;

/** 开馈源 GUI 的一次性参数。顶层 class，禁止塞进 Screen。 */
public final class RadarFeedOpenSnap {
    public final BlockPos worldPos;
    public final int entityId;
    public final BlockPos localPos;
    public final float ghz;
    public final float hpbw;
    public final int apW;
    public final int apH;
    public final int apBlocks;
    public final float feedAlong;

    public RadarFeedOpenSnap(BlockPos worldPos, int entityId, BlockPos localPos,
                             float ghz, float hpbw, int apW, int apH, float feedAlong) {
        this(worldPos, entityId, localPos, ghz, hpbw, apW, apH, Math.max(1, apW) * Math.max(1, apH), feedAlong);
    }

    public RadarFeedOpenSnap(BlockPos worldPos, int entityId, BlockPos localPos,
                             float ghz, float hpbw, int apW, int apH, int apBlocks, float feedAlong) {
        this.worldPos = worldPos == null ? BlockPos.ZERO : worldPos.immutable();
        this.entityId = entityId;
        this.localPos = localPos == null ? BlockPos.ZERO : localPos.immutable();
        this.ghz = ghz;
        this.hpbw = hpbw;
        this.apW = apW;
        this.apH = apH;
        this.apBlocks = Math.max(1, apBlocks);
        this.feedAlong = feedAlong;
    }
}
