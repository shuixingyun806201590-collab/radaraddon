package com.yourname.radaraddon.vs2;

import net.minecraft.world.phys.Vec3;

/** A missing shipyard column is unresolved geometry, not a voxel miss. */
public record WorldShipRayCheck(WorldShipRayHit hit, boolean complete, Vec3 knownEnd) {}
