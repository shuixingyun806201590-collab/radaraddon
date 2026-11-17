package com.yourname.radaraddon.cannon.giant;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/** ROT-2b: a queued "look for a gun here" after a block was placed (end of server tick). Top-level record. */
public record GiantPlaceJob(ResourceKey<Level> dimension, BlockPos pos, @Nullable UUID player) {
}
