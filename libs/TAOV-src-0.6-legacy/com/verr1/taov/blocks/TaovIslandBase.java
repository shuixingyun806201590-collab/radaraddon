package com.verr1.taov.blocks;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public abstract class TaovIslandBase extends TaovBlockEntityBase {
   public TaovIslandBase(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
   }

   public void initializeServer() {
      super.initializeServer();
   }

   public void lazyTickServer() {
      super.lazyTickServer();
   }

   public void tickServer() {
      super.tickServer();
   }
}
