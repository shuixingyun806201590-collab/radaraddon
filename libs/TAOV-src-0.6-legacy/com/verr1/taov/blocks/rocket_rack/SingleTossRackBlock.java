package com.verr1.taov.blocks.rocket_rack;

import com.simibubi.create.foundation.block.IBE;
import com.simibubi.create.foundation.gui.ScreenOpener;
import com.verr1.controlcraft.content.gui.factory.CimulinkUIFactory;
import com.verr1.controlcraft.foundation.api.common.ISignalHandler;
import com.verr1.taov.blocks.FullRotationBlock;
import com.verr1.taov.blocks.IInventoryHolder;
import com.verr1.taov.blocks.ScreenBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.jetbrains.annotations.NotNull;

public abstract class SingleTossRackBlock<T extends BlockEntity & IInventoryHolder & ISingleSlotItemHandler & IRedstoneListener>
   extends FullRotationBlock
   implements IBE<T>,
   ScreenBlock,
   ISignalHandler {
   public SingleTossRackBlock(Properties properties) {
      super(properties);
   }

   public void m_6861_(
      @NotNull BlockState state, @NotNull Level worldIn, @NotNull BlockPos pos, @NotNull Block blockIn, @NotNull BlockPos fromPos, boolean isMoving
   ) {
      super.onNeighborChanged(state, worldIn, pos, blockIn, fromPos, isMoving);
   }

   public void m_6810_(@NotNull BlockState state, @NotNull Level world, @NotNull BlockPos blockPos, @NotNull BlockState state1, boolean p_60519_) {
      this.withBlockEntityDo(world, blockPos, rec$ -> ((IInventoryHolder)rec$).dropInventory());
      super.m_6810_(state, world, blockPos, state1, p_60519_);
   }

   @NotNull
   public InteractionResult m_6227_(
      @NotNull BlockState state,
      @NotNull Level worldIn,
      @NotNull BlockPos pos,
      @NotNull Player player,
      @NotNull InteractionHand handIn,
      @NotNull BlockHitResult hit
   ) {
      ItemStack is = player.m_21120_(InteractionHand.MAIN_HAND);
      if (is.m_41619_() && worldIn.f_46443_ && !player.m_6144_()) {
         this.displayScreen(pos);
         return InteractionResult.SUCCESS;
      } else if (worldIn.f_46443_) {
         return InteractionResult.PASS;
      } else {
         BlockEntity be = worldIn.m_7702_(pos);
         if (!this.getBlockEntityClass().isInstance(be)) {
            return InteractionResult.PASS;
         } else {
            T rack = (T)this.getBlockEntityClass().cast(be);
            if (player.m_6144_() && is.m_41619_()) {
               ItemStack s = rack.extractItem(1, false);
               player.m_36176_(s, false);
               return InteractionResult.PASS;
            } else if (this.filterItem(is)) {
               ItemStack s = rack.insertItem(is, false);
               if (!player.m_7500_()) {
                  player.m_21008_(handIn, s);
               }

               player.m_150109_().m_6596_();
               return InteractionResult.SUCCESS;
            } else {
               return InteractionResult.PASS;
            }
         }
      }
   }

   protected abstract boolean filterItem(ItemStack var1);

   @OnlyIn(Dist.CLIENT)
   @Override
   public void displayScreen(BlockPos p) {
      ScreenOpener.open(CimulinkUIFactory.createNameOnlyScreen(p));
   }

   public void accept(Level level, BlockState blockState, BlockPos blockPos, Direction direction, int i) {
      this.withBlockEntityDo(level, blockPos, be -> ((IRedstoneListener)be).onRedstoneUpdate(i));
   }
}
