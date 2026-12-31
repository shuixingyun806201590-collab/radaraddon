package com.yourname.radaraddon.aam;

import net.minecraft.core.BlockPos;

public record MountShiftOpen(BlockPos pos, int packed, int entityId, boolean reply) {}
