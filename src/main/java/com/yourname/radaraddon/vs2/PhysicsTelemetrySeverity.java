package com.yourname.radaraddon.vs2;

/** 物理遥测总严重度。顶层类：禁止放进 {@link PhysicsTelemetry}（Forge EventBus/包解码 CNF）。 */
public enum PhysicsTelemetrySeverity {
    OK, WARN, CRITICAL
}
