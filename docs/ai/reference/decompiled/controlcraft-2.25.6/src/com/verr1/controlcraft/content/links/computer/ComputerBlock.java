package com.verr1.controlcraft.content.links.computer;

import com.simibubi.create.foundation.block.IBE;
import com.simibubi.create.foundation.gui.ScreenOpener;
import com.verr1.controlcraft.content.gui.factory.GenericUIFactory;
import com.verr1.controlcraft.registry.ControlCraftBlockEntities;
import javax.annotation.ParametersAreNonnullByDefault;
import net.minecraft.MethodsReturnNonnullByDefault;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.StateDefinition.Builder;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

@ParametersAreNonnullByDefault
@MethodsReturnNonnullByDefault
public class ComputerBlock extends HorizontalDirectionalBlock implements IBE<ComputerBlockEntity> {
   public static final String ID = "computer";

   public ComputerBlock(Properties p_52591_) {
      super(p_52591_);
   }

   public void m_7926_(Builder<Block, BlockState> builder) {
      builder.m_61104_(new Property[]{f_54117_});
      super.m_7926_(builder);
   }

   public BlockState m_5573_(BlockPlaceContext context) {
      return (BlockState)this.m_49966_().m_61124_(f_54117_, context.m_8125_().m_122424_());
   }

   @OnlyIn(Dist.CLIENT)
   public void displayScreen(BlockPos pos) {
      ScreenOpener.open(GenericUIFactory.createComputerScreen(pos));
   }

   public InteractionResult m_6227_(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
      if (hand == InteractionHand.MAIN_HAND && !player.m_6144_() && player.m_21120_(InteractionHand.MAIN_HAND).m_41619_()) {
         if (level.f_46443_) {
            this.displayScreen(pos);
         }

         return InteractionResult.SUCCESS;
      } else {
         return InteractionResult.PASS;
      }
   }

   public Class<ComputerBlockEntity> getBlockEntityClass() {
      return ComputerBlockEntity.class;
   }

   public BlockEntityType<? extends ComputerBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends ComputerBlockEntity>)ControlCraftBlockEntities.COMPUTER_BLOCKENTITY.get();
   }
}
