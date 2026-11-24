package com.verr1.taov.unstable.blocks;

import com.verr1.taov.blocks.TaovBlockEntityBase;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public class AiUtilBlockEntity extends TaovBlockEntityBase {
   public AiUtilBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
      super(type, pos, state);
   }

   @Override
   public void lazyTickServer() {
      super.lazyTickServer();
      this.activeJoinAI();
   }
}
