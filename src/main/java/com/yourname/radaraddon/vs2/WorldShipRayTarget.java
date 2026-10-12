package com.yourname.radaraddon.vs2;

import net.minecraft.world.phys.AABB;

/** Main-thread, one-tick ship broadphase snapshot. Never handed to background workers. */
public record WorldShipRayTarget(Object ship, long id, AABB bounds) {}
