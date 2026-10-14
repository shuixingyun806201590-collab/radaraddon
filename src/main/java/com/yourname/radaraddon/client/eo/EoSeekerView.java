package com.yourname.radaraddon.client.eo;

import net.minecraft.world.phys.Vec3;

/** Local per-missile view memory; never changes the missile's physical flight state. */
public record EoSeekerView(float yaw, float pitch, float zoom, long trackedShip, Vec3 aim, Vec3 localSurface) {}
