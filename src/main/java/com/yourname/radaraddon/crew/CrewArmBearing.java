package com.yourname.radaraddon.crew;

import net.minecraft.world.phys.Vec3;

/** Measured direction and RF type. Deliberately excludes source id, range and coordinates. */
public record CrewArmBearing(Vec3 direction,int kind) {}
