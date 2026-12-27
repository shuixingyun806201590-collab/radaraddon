package com.yourname.radaraddon.director;

import net.minecraft.world.phys.Vec3;

/** Detached point and quaternion. No mutable VS, Create or level references. */
public record NativePose(Vec3 point, double x, double y, double z, double w) {}
