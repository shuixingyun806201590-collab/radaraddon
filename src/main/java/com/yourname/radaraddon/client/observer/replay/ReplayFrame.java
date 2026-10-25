package com.yourname.radaraddon.client.observer.replay;

import java.util.List;

public record ReplayFrame(long timeMillis, List<ReplayPose> poses, List<ReplayProjectile> projectiles) {
    public ReplayFrame { poses = List.copyOf(poses); projectiles = List.copyOf(projectiles); }
}
