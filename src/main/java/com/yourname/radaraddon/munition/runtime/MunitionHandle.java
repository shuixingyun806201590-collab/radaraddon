package com.yourname.radaraddon.munition.runtime;

import java.util.UUID;
import net.minecraft.world.phys.Vec3;

/** Stable identity; representation/entity IDs are deliberately not identity. */
public record MunitionHandle(UUID id, long generation, Vec3 position, Vec3 velocity,
                             boolean virtual, boolean awaitingTerrain) {}
