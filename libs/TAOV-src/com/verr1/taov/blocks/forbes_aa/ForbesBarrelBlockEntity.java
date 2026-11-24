package com.verr1.taov.blocks.forbes_aa;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import rbasamoyai.createbigcannons.cannons.autocannon.AutocannonBlockEntity;

public class ForbesBarrelBlockEntity extends AutocannonBlockEntity {
   public ForbesBarrelBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
      super(type, pos, state);
   }
}
