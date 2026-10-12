package com.yourname.radaraddon.vs2;

/**
 * VS 物理负载档。必须独立顶层枚举，禁止 {@code PhysicsLoadGovernor$Load}。
 */
public enum PhysicsLoad {
	OK, WARN, CRITICAL
}
