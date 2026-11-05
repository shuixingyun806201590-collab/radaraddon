package com.yourname.radaraddon.bombsight;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/** NB-1: the sight a player sits in. Top-level record (stored in a static map). */
public record NordenSeat(ResourceKey<Level> dimension, BlockPos pos) {}
