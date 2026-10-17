package com.yourname.radaraddon.client;

import net.minecraft.world.phys.Vec3;

/** One sorted translucent patch, relative to the camera. */
public record ConventionalShockwavePuff(Vec3 at, double width, double height,
        double roll, float red, float green, float blue, float alpha, int variant) {}
