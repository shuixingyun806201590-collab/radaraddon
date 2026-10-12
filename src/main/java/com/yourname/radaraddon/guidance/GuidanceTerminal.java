package com.yourname.radaraddon.guidance;

/**
 * 末制导律。必须顶层类：挂在 tick 路径上的 {@code GuidanceContract$Terminal}
 * 会在 Forge {@code ModuleClassLoader} 下 {@code NoClassDefFoundError}。
 */
public enum GuidanceTerminal {
    PROPORTIONAL, APN, PURSUIT, LASER_SPOT, ANTI_RADIATION, AUTONOMOUS_CONE
}
