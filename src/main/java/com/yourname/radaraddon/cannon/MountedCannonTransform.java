package com.yourname.radaraddon.cannon;

import net.minecraft.world.phys.Vec3;

/** Maps the mount's local coordinates to the current carrier frame without a loader dependency. */
@FunctionalInterface
interface MountedCannonTransform {
    Vec3 toGlobalVector(Vec3 local, float partial);
}
