package com.yourname.radaraddon.guidance;

/**
 * 辐射源种类。必须独立顶层类，禁止 {@code RadiatingEmitterIndex$Kind}
 *（Forge ModuleClassLoader 在 BE tick 会 CNF，jar 里有 $Kind 也会炸）。
 */
public enum RadiatingEmitterKind {
    SEARCH, TRACKING, AIRBORNE, JAMMER
}
