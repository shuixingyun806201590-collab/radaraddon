package com.yourname.radaraddon.eo;

import net.minecraft.world.phys.Vec3;

record OpticalRayHit(OpticalTargetRef target, Vec3 point, OpticalVisibility visibility, String reason, double transmission) {
    OpticalRayHit(OpticalTargetRef target, Vec3 point, OpticalVisibility visibility, String reason) { this(target, point, visibility, reason, 1); }
}
