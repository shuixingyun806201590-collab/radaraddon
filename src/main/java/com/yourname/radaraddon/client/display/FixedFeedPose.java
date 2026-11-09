package com.yourname.radaraddon.client.display;

import net.minecraft.world.phys.Vec3;

/** Immutable settings for one normal world render through a fixed sensor lens. */
record FixedFeedPose(boolean barrel, long generation, Vec3 eye, float yaw, float pitch, float fov) {
    static int designatorAltitude(boolean pack, int viewChunks) {
        // BSL fog attenuates the target before the effective render-distance boundary.
        return pack ? (int)Math.max(16, Math.min(DesignatorFeedCapture.CAM_ALT, Math.round(0.70 * 16 * viewChunks)))
                : (int)DesignatorFeedCapture.CAM_ALT;
    }

    static FixedFeedPose satellite(long generation, Vec3 focus, boolean pack, int viewChunks) {
        return new FixedFeedPose(false, generation, focus.add(0, designatorAltitude(pack, viewChunks), 0), -180f, 90f, 75f);
    }

    boolean stillWanted() {
        return barrel ? FcrBarrelFeedCapture.wants(this) : DesignatorFeedCapture.wants(this);
    }
}
