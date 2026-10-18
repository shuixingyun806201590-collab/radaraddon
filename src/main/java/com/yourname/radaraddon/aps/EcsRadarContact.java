package com.yourname.radaraddon.aps;

import net.minecraft.world.phys.Vec3;
import java.util.UUID;

/** A measured sample. Coasting must not dereference the target entity. */
public record EcsRadarContact(UUID id, Vec3 pos, Vec3 velocity, String type, long observedAt) {}
