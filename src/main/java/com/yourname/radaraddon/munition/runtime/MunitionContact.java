package com.yourname.radaraddon.munition.runtime;

import com.yourname.radaraddon.vs2.WorldShipRayHit;
import net.minecraft.world.phys.Vec3;

/** Exact block/ship geometry plus the world sweep, not a ship bounding-box impact. */
public record MunitionContact(Vec3 from,Vec3 to,WorldShipRayHit hit) {}
