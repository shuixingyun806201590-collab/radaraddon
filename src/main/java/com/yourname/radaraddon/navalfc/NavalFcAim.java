package com.yourname.radaraddon.navalfc;

/**
 * 瞄准指令。必须是独立顶层类：挂在 {@code NavalFcSlewBridgeInner} 上的内部 record
 * 会在 Forge {@code ModuleClassLoader} 下变成 {@code NoClassDefFoundError}，整船转向静默失效。
 */
public final class NavalFcAim {
    public final double yaw;
    public final double pitch;
    public final boolean horizontal;
    /** 弹道导弹高低档：不要被视线火控 horizontalMode 把俯仰打成 0。 */
    public final boolean forcePitch;

    public NavalFcAim(double yaw, double pitch, boolean horizontal) {
        this(yaw, pitch, horizontal, false);
    }

    public NavalFcAim(double yaw, double pitch, boolean horizontal, boolean forcePitch) {
        this.yaw = yaw;
        this.pitch = pitch;
        this.horizontal = horizontal;
        this.forcePitch = forcePitch;
    }
}
