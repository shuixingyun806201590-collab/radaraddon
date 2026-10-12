package com.yourname.radaraddon.vs2;

/**
 * VS 物理管线指标。必须独立顶层类，禁止 {@code VS2ReflectionHelper$PipelineMetrics}。
 */
public record VsPipelineMetrics(double tps, boolean running, int voxels, boolean hooked) {
	public static final VsPipelineMetrics NONE = new VsPipelineMetrics(-1, false, -1, false);
}
