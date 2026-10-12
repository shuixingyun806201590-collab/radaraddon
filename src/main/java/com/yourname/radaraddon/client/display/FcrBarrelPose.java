package com.yourname.radaraddon.client.display;

import net.minecraft.world.phys.Vec3;

/** 火控炮管离屏镜头位姿；必须是顶层类型，避免渲染路径加载内部 record。 */
public record FcrBarrelPose(Vec3 tip, float yawDeg, float pitchDeg, boolean assembled) {
}
