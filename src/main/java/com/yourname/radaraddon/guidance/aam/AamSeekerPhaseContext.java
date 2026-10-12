package com.yourname.radaraddon.guidance.aam;

/**
 * 空空导引头阶段。必须顶层 record：{@code AamSeekerLogic$SeekerPhaseContext} 会在制导 tick 下 CNF。
 */
public record AamSeekerPhaseContext(boolean terminal, boolean forceTerminal) {
    public static AamSeekerPhaseContext of(boolean terminal) {
        return new AamSeekerPhaseContext(terminal, terminal);
    }
}
