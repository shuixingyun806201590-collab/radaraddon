package com.verr1.taov.unstable.blocks;

import com.simibubi.create.foundation.block.IBE;
import com.verr1.controlcraft.foundation.api.common.ISignalHandler;
import com.verr1.taov.blocks.DirectionBaseBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.jetbrains.annotations.NotNull;

public abstract class AIBaseBlock<T extends BlockEntity> extends DirectionBaseBlock implements IBE<T> {
   protected AIBaseBlock(Properties p_52591_) {
      super(p_52591_.m_60913_(-1.0F, 3600000.0F));
   }

   @OnlyIn(Dist.CLIENT)
   public abstract void displayScreen(BlockPos var1);

   public void m_6861_(
      @NotNull BlockState state, @NotNull Level worldIn, @NotNull BlockPos pos, @NotNull Block blockIn, @NotNull BlockPos fromPos, boolean isMoving
   ) {
      if (this instanceof ISignalHandler handler) {
         handler.onNeighborChanged(state, worldIn, pos, blockIn, fromPos, isMoving);
      }
   }

   @NotNull
   public InteractionResult m_6227_(BlockState state, Level worldIn, BlockPos pos, Player player, InteractionHand handIn, BlockHitResult hit) {
      if (worldIn.f_46443_ && handIn == InteractionHand.MAIN_HAND && player.m_21120_(InteractionHand.MAIN_HAND).m_41619_() && !player.m_6144_()) {
         this.displayScreen(pos);
         return InteractionResult.SUCCESS;
      } else {
         return InteractionResult.PASS;
      }
   }
}
