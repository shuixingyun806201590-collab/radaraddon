package com.yourname.radaraddon.client;

import net.minecraft.world.phys.Vec3;

/** Camera-relative endpoints and smoke ages, sorted globally for translucent compositing. */
public record MissileTrailSegment(Vec3 a,Vec3 b,Vec3 sideA,Vec3 sideB,double ageA,double ageB,
 double widthA,double widthB,double distanceSquared,long seed) {}
