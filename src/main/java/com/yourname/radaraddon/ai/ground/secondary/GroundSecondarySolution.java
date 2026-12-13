package com.yourname.radaraddon.ai.ground.secondary;

import com.yourname.radaraddon.rcws.RcwsBallistics.Vec3d;

/** A barrel direction and intercept time, in world blocks and game ticks. */
public record GroundSecondarySolution(Vec3d direction, double ticks) {}
