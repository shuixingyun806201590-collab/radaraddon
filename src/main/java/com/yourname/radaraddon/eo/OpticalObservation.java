package com.yourname.radaraddon.eo;

import net.minecraft.world.phys.Vec3;

/** position/velocity are present only for a successful measured observation. */
public record OpticalObservation(OpticalTargetRef target, Vec3 position, Vec3 velocity,
                                 long tick, OpticalChannel channel, double quality,
                                 OpticalVisibilityResult visibility) {
    public OpticalObservation {
        quality = Double.isFinite(quality) ? Math.max(0, Math.min(1, quality)) : 0;
        if (visibility == null || !visibility.clear()) { position = null; velocity = Vec3.ZERO; quality = 0; }
    }
}
