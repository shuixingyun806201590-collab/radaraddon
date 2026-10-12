package com.yourname.radaraddon.guidance;

import com.yourname.radaraddon.GuidanceMode;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

/**
 * 制导合同快照。必须顶层类：{@code GuidanceContract$Spec} 在 EventBus tick
 * 下会 {@code NoClassDefFoundError}（与 {@code GuidanceContract$Terminal} 同坑）。
 */
public record GuidanceContractSpec(
        long trackId,
        long shipId,
        GuidanceMode mode,
        GuidanceMidcourse midcourse,
        GuidanceTerminal terminal,
        GuidanceLostPolicy lostPolicy,
        boolean requiresIllumination,
        boolean arm,
        @Nullable BlockPos armEmitter,
        boolean ownsSteering
) {
    public GuidanceContractSpec withEmitter(@Nullable BlockPos emitter) {
        return new GuidanceContractSpec(trackId, shipId, mode, midcourse, terminal, lostPolicy,
                requiresIllumination, arm, emitter, ownsSteering);
    }

    public GuidanceContractSpec withTrack(long tid, long sid) {
        return new GuidanceContractSpec(tid, sid, mode, midcourse, terminal, lostPolicy,
                requiresIllumination, arm, armEmitter, ownsSteering);
    }
}
