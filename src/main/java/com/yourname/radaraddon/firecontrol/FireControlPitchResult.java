package com.yourname.radaraddon.firecontrol;

/** 仰角搜索中间结果。必须独立顶层类，禁止 {@code FireControlSolver$PitchResult}。 */
public record FireControlPitchResult(boolean ok, double pitchDeg, double yawDeg, int tofTicks, String reason) {
}
