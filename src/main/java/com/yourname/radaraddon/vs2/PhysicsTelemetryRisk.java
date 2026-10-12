package com.yourname.radaraddon.vs2;

/** 单船风险。顶层类：禁止放进 {@link PhysicsTelemetry}（Forge EventBus/包解码 CNF）。 */
public enum PhysicsTelemetryRisk {
    LOW, MED, HIGH, CRITICAL
}
