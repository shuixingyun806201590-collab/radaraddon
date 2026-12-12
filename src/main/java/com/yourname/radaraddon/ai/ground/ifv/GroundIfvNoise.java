package com.yourname.radaraddon.ai.ground.ifv;

import net.minecraft.world.phys.Vec3;

/** Immutable event-time location; ship id prevents a dismounted player reusing a hull's old sound. */
record GroundIfvNoise(long shipId, Vec3 point, double radius, long heardAt) {}
