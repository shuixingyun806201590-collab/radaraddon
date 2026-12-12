package com.yourname.radaraddon.ai.ground.ifv;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Loaded body resolved for this call only; never retained across ticks or returned from a provider. */
record GroundIfvTargetBody(Vec3 position, Vec3 velocity, double radius, AABB bounds) {}
