package com.yourname.radaraddon.sensor;

/**
 * 机载脉冲多普勒 / AESA 的信号处理参数。雷达方程按“50 m 船体 2 km 过门限”标定，战斗机截面只够几百米；
 * 机载雷达靠长驻留相干积累补回：AESA（多 PRF）对 12×4×12 战斗机迎头约 5 km，
 * 机械 PD（单 PRF，3×3 碟）约 3 km。标定探针：tools/ai/test_airborne_self_exclusion.py。纯 Java。
 */
public final class AirborneRf {
    public static final double AESA_PROC_GAIN = 900.0;
    public static final double MECH_PD_PROC_GAIN = 200.0;

    private AirborneRf() {}
}
