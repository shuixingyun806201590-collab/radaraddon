package com.yourname.radaraddon.logistics.lift;

import net.minecraft.world.phys.Vec3;

/** Position is the bottom centre in world coordinates. Velocity is blocks/tick. */
public record FreightStep(Vec3 position, Vec3 velocity, boolean reached, boolean destroyed, boolean physical) {}
