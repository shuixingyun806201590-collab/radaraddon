package com.yourname.radaraddon.client.display;

import net.minecraft.world.phys.Vec3;

/** 潜望镜/激光吊舱的世界镜头位姿；顶层类型避免渲染路径加载 Outer$Inner。 */
public final class PeriscopeViewPose {
    public final Vec3 tip;
    public final float yaw;
    public final float pitch;
    public final float mast;
    public final boolean fromOperator;

    public PeriscopeViewPose(Vec3 tip, float yaw, float pitch, float mast, boolean fromOperator) {
        this.tip = tip;
        this.yaw = yaw;
        this.pitch = pitch;
        this.mast = mast;
        this.fromOperator = fromOperator;
    }
}
