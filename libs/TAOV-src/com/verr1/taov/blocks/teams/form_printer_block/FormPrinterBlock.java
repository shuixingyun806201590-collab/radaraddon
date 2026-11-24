package com.verr1.taov.blocks.teams.form_printer_block;

import com.simibubi.create.foundation.block.IBE;
import com.verr1.taov.index.TaovItems;
import com.verr1.taov.index.blocks.TaovMainBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.StateDefinition.Builder;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

public class FormPrinterBlock extends HorizontalDirectionalBlock implements IBE<FormPrinterBlockEntity> {
   public static final String ID = "form_printer";

   public FormPrinterBlock(Properties p_52591_) {
      super(p_52591_);
   }

   public InteractionResult m_6227_(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult result) {
      if (level.f_46443_) {
         return InteractionResult.SUCCESS;
      } else {
         ItemStack held = player.m_21120_(hand);
         if (level.m_7702_(pos) instanceof FormPrinterBlockEntity fbe) {
            if (held.m_41720_() == TaovItems.EMERALD_CHEQUE.get() && held.m_41613_() >= 1) {
               if (!fbe.inventory.getStackInSlot(0).m_41619_()) {
                  return InteractionResult.PASS;
               }

               fbe.printForm();
               held.m_41774_(1);
            } else if (held.m_41619_()) {
               player.m_21008_(hand, fbe.extractItem());
            }
         }

         return InteractionResult.SUCCESS;
      }
   }

   public VoxelShape m_5940_(BlockState p_220053_1_, BlockGetter p_220053_2_, BlockPos p_220053_3_, CollisionContext p_220053_4_) {
      return Block.m_49796_(0.0, 0.0, 0.0, 16.0, 5.0, 16.0);
   }

   public VoxelShape m_5939_(BlockState p_220071_1_, BlockGetter p_220071_2_, BlockPos p_220071_3_, CollisionContext p_220071_4_) {
      return Block.m_49796_(0.0, 0.0, 0.0, 16.0, 5.0, 16.0);
   }

   protected void m_7926_(Builder<Block, BlockState> context) {
      context.m_61104_(new Property[]{f_54117_});
   }

   @Nullable
   public BlockState m_5573_(BlockPlaceContext context) {
      return (BlockState)super.m_5573_(context).m_61124_(f_54117_, context.m_8125_().m_122424_());
   }

   public Class<FormPrinterBlockEntity> getBlockEntityClass() {
      return FormPrinterBlockEntity.class;
   }

   public BlockEntityType<? extends FormPrinterBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends FormPrinterBlockEntity>)TaovMainBlockEntities.FORM_PRINTER.get();
   }
}
