package com.yourname.radaraddon.guidance.aam;

/**
 * 空空导引头判定。必须顶层 enum：{@code AamSeekerLogic$Outcome} 会在制导 tick 下 CNF。
 */
public enum AamSeekerOutcome {
    OK, LOST, SEDUCED, AIRBURST
}
