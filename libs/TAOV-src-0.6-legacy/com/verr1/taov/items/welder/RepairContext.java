package com.verr1.taov.items.welder;

import net.minecraft.core.BlockPos;

public record RepairContext(BlockPos newAnchor, BlockPos originalAnchor) {
}
