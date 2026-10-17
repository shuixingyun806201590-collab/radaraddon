package com.yourname.radaraddon.client;

import net.minecraft.world.phys.Vec3;

/** Camera-relative endpoints and smoke ages, sorted globally for translucent compositing. */
public record MissileTrailSegment(Vec3 a,Vec3 b,double ageA,double ageB,double distanceSquared,long seed) {}
