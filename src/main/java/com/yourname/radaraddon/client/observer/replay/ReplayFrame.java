package com.yourname.radaraddon.client.observer.replay;

import java.util.List;

/** One sample. vanished (v3) lists projectiles seen in the previous sample and gone in this one. */
public record ReplayFrame(long timeMillis, List<ReplayPose> poses, List<ReplayProjectile> projectiles, List<ReplayVanish> vanished) {
    public ReplayFrame { poses = List.copyOf(poses); projectiles = List.copyOf(projectiles); vanished = List.copyOf(vanished); }
    public ReplayFrame(long timeMillis, List<ReplayPose> poses, List<ReplayProjectile> projectiles) {
        this(timeMillis, poses, projectiles, List.of());
    }
}
