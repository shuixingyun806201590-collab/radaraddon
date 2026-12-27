package com.yourname.radaraddon.director;

import net.minecraft.world.phys.Vec3;

/** All four components must come from the same VS transform, including when mass moves. */
public record NativeHull(NativePose pose, Vec3 pivot, Vec3 scale) {}
