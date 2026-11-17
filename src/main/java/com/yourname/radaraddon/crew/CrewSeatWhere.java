package com.yourname.radaraddon.crew;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/** CREW-P1: where a seat id's block entity is loaded ({@link CrewSeatIndex}). Top-level. */
public record CrewSeatWhere(ResourceKey<Level> dim, BlockPos pos) {}
