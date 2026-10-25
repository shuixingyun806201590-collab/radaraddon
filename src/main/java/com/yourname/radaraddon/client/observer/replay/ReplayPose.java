package com.yourname.radaraddon.client.observer.replay;

/** Render-space basis retains ship rotation and scale without a dependency on a physics engine. */
public record ReplayPose(long id, ReplayVec3 position, ReplayVec3 axisX, ReplayVec3 axisY, ReplayVec3 axisZ) {}
