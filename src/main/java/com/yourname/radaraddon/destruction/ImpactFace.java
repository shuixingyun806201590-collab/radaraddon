package com.yourname.radaraddon.destruction;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/** Where a motion segment first enters a block, and through which face. */
public record ImpactFace(Vec3 point, Direction face) {}
