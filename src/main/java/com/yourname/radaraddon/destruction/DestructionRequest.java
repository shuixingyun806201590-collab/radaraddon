package com.yourname.radaraddon.destruction;

import java.util.UUID;
import net.minecraft.world.phys.Vec3;

/** All positions here are world positions. A ship cell is carried separately by DamageCellRef. */
public record DestructionRequest(UUID id, UUID source, UUID owner, long seed, Vec3 center,
                                 Vec3 direction, WarheadDestructionProfile profile) {}
