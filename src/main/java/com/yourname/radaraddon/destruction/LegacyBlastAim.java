package com.yourname.radaraddon.destruction;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/** World aim point for a block-entry blast, plus the cell a ray may hit first. Top-level: fire-bomb ticks hold this. */
public record LegacyBlastAim(@Nullable Vec3 point, @Nullable BlockPos ignore) {}
