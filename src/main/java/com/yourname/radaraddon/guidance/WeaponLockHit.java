package com.yourname.radaraddon.guidance;

import com.yourname.radaraddon.GuidanceMode;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

/**
 * 发射找锁结果。必须顶层 record：{@code WeaponAssignment$LockHit} 会在制导 tick 下 CNF。
 */
public record WeaponLockHit(
        long shipId,
        GuidanceMode mode,
        @Nullable BlockPos armEmitter,
        boolean laserIllum,
        TrackFileSource source,
        BlockPos sensorPos
) {}
