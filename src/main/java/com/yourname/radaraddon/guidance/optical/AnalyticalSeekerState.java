package com.yourname.radaraddon.guidance.optical;

import com.yourname.radaraddon.guidance.modular.SensorSample;

/** 单枚导弹复用的解析导引头状态（顶层类，满足 Forge ModuleClassLoader 规范）。 */
public final class AnalyticalSeekerState {
    public final SensorSample sample = new SensorSample();
    public final TargetFeatureTemplate template = new TargetFeatureTemplate();

    public AnalyticalSeekerState() {}
}
