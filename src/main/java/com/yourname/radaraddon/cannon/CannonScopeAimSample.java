package com.yourname.radaraddon.cannon;

import net.minecraft.world.phys.Vec3;

/**
 * 炮镜瞄准采样。独立顶层类：原先塞在 {@code CannonScopeAim} 内部 record，
 * Forge {@code ModuleClassLoader} 会在客户端每帧 {@code refreshAim} 时 {@code ClassNotFoundException}。
 */
public record CannonScopeAimSample(Vec3 tip, Vec3 look, float yawDeg, float pitchDeg, boolean assembled) {}
