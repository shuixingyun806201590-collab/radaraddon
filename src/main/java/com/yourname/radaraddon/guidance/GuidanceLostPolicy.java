package com.yourname.radaraddon.guidance;

/** 失锁策略。顶层 enum，禁止做成 {@code GuidanceContract} 内部类。 */
public enum GuidanceLostPolicy {
    BALLISTIC_WOBBLE, MEMORY_THEN_HOJ, MEMORY_THEN_LOST
}
