package com.yourname.radaraddon.turret;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;

record TurretMoveCell(BlockPos src, BlockPos dst, BlockState state, @Nullable CompoundTag nbt) {}
