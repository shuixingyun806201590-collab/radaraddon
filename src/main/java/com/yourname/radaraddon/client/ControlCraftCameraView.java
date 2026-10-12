package com.yourname.radaraddon.client;

import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** 控制学/世界镜头快照。独立顶层类，禁止做成 {@code ControlCraftCameraCompat} 内部 record。 */
public record ControlCraftCameraView(Vec3 pos, Vector3f look, Vector3f up) {}
