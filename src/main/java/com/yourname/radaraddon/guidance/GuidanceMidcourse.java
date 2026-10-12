package com.yourname.radaraddon.guidance;

/** 中段制导。顶层 enum，禁止做成 {@code GuidanceContract} 内部类。 */
public enum GuidanceMidcourse {
    INERTIAL_DATALINK, BEAM_RIDER, NONE
}
