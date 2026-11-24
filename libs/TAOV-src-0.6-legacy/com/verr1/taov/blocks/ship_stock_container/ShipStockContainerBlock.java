package com.verr1.taov.blocks.ship_stock_container;

import com.simibubi.create.foundation.block.IBE;
import com.verr1.taov.index.blocks.TaovMainBlockEntities;
import com.verr1.taov.items.TradeStockItem;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.StateDefinition.Builder;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.NotNull;

public class ShipStockContainerBlock extends DirectionalBlock implements IBE<ShipStockContainerBlockEntity> {
   public static final String ID = "ship_stock_container";

   public ShipStockContainerBlock(Properties p_52591_) {
      super(p_52591_);
   }

   @NotNull
   public InteractionResult m_6227_(
      @NotNull BlockState state,
      @NotNull Level level,
      @NotNull BlockPos pos,
      @NotNull Player player,
      @NotNull InteractionHand handIn,
      @NotNull BlockHitResult hit
   ) {
      if (level.m_5776_()) {
         return InteractionResult.SUCCESS;
      } else {
         BlockEntity be = this.getBlockEntity(level, pos);
         ItemStack stack = player.m_21120_(handIn);
         if (!level.m_5776_() && be instanceof ShipStockContainerBlockEntity sbe) {
            if (!sbe.isOnShip()) {
               return InteractionResult.PASS;
            }

            if (stack.m_41619_()) {
               player.m_21008_(handIn, sbe.extractStock());
               return InteractionResult.SUCCESS;
            }

            if (stack.m_41720_() instanceof TradeStockItem) {
               if (stack.m_41782_() && stack.m_41783_().m_128441_("ToHarbor")) {
                  return InteractionResult.PASS;
               }

               if (sbe.insertStock(stack)) {
                  player.m_21008_(handIn, ItemStack.f_41583_);
               }

               return InteractionResult.CONSUME;
            }
         }

         if (level.m_5776_()) {
         }

         return InteractionResult.PASS;
      }
   }

   protected void m_7926_(Builder<Block, BlockState> context) {
      context.m_61104_(new Property[]{f_52588_});
   }

   public Class<ShipStockContainerBlockEntity> getBlockEntityClass() {
      return ShipStockContainerBlockEntity.class;
   }

   public BlockEntityType<? extends ShipStockContainerBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends ShipStockContainerBlockEntity>)TaovMainBlockEntities.SHIP_STOCK_CONTAINER.get();
   }
}
