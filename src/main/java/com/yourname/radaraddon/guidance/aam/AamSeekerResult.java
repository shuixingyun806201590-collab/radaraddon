package com.yourname.radaraddon.guidance.aam;

import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 空空导引头结果。必须顶层 record：{@code AamSeekerLogic$Result} 会在制导 tick 下 CNF。
 */
public record AamSeekerResult(
        AamSeekerOutcome outcome, @Nullable Vec3 aimOverride, boolean datalinkFresh, double searchInflate
) {
    public static AamSeekerResult ok() {
        return new AamSeekerResult(AamSeekerOutcome.OK, null, true, 0);
    }

    public static AamSeekerResult okInertial(double inflate) {
        return new AamSeekerResult(AamSeekerOutcome.OK, null, false, inflate);
    }

    public static AamSeekerResult lost() {
        return new AamSeekerResult(AamSeekerOutcome.LOST, null, false, 0);
    }

    public static AamSeekerResult seduced(Vec3 p) {
        return new AamSeekerResult(AamSeekerOutcome.SEDUCED, p, false, 0);
    }

    public static AamSeekerResult airburst() {
        return new AamSeekerResult(AamSeekerOutcome.AIRBURST, null, false, 0);
    }
}
