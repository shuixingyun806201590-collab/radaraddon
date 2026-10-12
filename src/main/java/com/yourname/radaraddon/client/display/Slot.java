package com.yourname.radaraddon.client.display;

import com.mojang.blaze3d.pipeline.TextureTarget;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

final class Slot {
    final BlockPos peri;
    @Nullable TextureTarget target;
    boolean textureRegistered;
    boolean hasFrame;
    boolean mirroring;
    boolean tipInWater;
    boolean lastTipWater;
    long frameId;
    long lastCaptureMs;
    long captureIntervalMs;
    int errorStrikes;
    long pauseUntilMs;
    long wantUntilMs;

    Slot(BlockPos peri, long baseIntervalMs) {
        this.peri = peri.immutable();
        this.captureIntervalMs = baseIntervalMs;
    }
}
