package com.yourname.radaraddon.vs2;

/**
 * A/B 对比阶段。独立顶层枚举：禁止挂在 EventBus 的 {@code PhysBenchExperiment} 上
 * （Forge ModuleClassLoader 对 {@code Outer$Inner} 会 CNF）。
 */
public enum PhysBenchPhase {
    IDLE, PREP_A, WARM_A, SAMPLE_A, PREP_B, WARM_B, SAMPLE_B, DONE
}
