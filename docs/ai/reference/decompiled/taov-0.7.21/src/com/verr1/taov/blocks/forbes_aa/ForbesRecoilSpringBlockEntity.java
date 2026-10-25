package com.verr1.taov.blocks.forbes_aa;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import rbasamoyai.createbigcannons.cannons.autocannon.recoil_spring.AutocannonRecoilSpringBlockEntity;

public class ForbesRecoilSpringBlockEntity extends AutocannonRecoilSpringBlockEntity {
   public ForbesRecoilSpringBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
      super(type, pos, state);
   }
}
