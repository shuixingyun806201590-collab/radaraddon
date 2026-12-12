package com.yourname.radaraddon.eo;

import net.minecraft.world.phys.Vec3;

public record OpticalVisibilityResult(OpticalVisibility visibility, Vec3 point,
                                      double transmission, String reason) {
    public OpticalVisibilityResult {
        if (visibility == null) visibility = OpticalVisibility.UNKNOWN;
        transmission = Double.isFinite(transmission) ? Math.max(0, Math.min(1, transmission)) : 0;
        if (reason == null) reason = "unknown";
    }
    public boolean clear() { return visibility == OpticalVisibility.CLEAR; }
    public boolean known() { return visibility != OpticalVisibility.UNKNOWN; }
}

