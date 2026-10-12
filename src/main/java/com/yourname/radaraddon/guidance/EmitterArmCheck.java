package com.yourname.radaraddon.guidance;

import org.jetbrains.annotations.Nullable;

/**
 * 反辐射照射检查结果。顶层类，禁止做成 {@code EmitterWatch} 内部 record
 *（{@code MissileGuidanceSystem} tick 会走到）。
 */
public record EmitterArmCheck(boolean guiding, boolean memory, @Nullable GuidanceContractSpec contract) {
    static EmitterArmCheck ok(GuidanceContractSpec c) {
        return new EmitterArmCheck(true, false, c);
    }

    static EmitterArmCheck memory(GuidanceContractSpec c) {
        return new EmitterArmCheck(true, true, c);
    }

    static EmitterArmCheck lost() {
        return new EmitterArmCheck(false, false, null);
    }
}
