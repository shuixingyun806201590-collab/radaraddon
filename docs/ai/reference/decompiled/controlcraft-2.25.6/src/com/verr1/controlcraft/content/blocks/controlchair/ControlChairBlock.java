package com.verr1.controlcraft.content.blocks.controlchair;

import com.simibubi.create.content.contraptions.actors.seat.SeatBlock;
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
import net.minecraft.world.item.DyeColor;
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
public class ControlChairBlock extends SeatBlock implements IBE<ControlChairBlockEntity> {
   public static final String ID = "control_chair";

   public ControlChairBlock(Properties properties) {
      super(properties, DyeColor.GRAY);
   }

   @OnlyIn(Dist.CLIENT)
   public void displayScreen(BlockPos pos) {
      ScreenOpener.open(GenericUIFactory.createControlChairScreen(pos));
   }

   protected void m_7926_(Builder<Block, BlockState> builder) {
      builder.m_61104_(new Property[]{HorizontalDirectionalBlock.f_54117_});
      super.m_7926_(builder);
   }

   public InteractionResult m_6227_(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
      if (hand == InteractionHand.MAIN_HAND && player.m_6144_() && player.m_21120_(InteractionHand.MAIN_HAND).m_41619_()) {
         if (level.f_46443_) {
            this.displayScreen(pos);
         }

         return InteractionResult.SUCCESS;
      } else {
         return super.m_6227_(state, level, pos, player, hand, hit);
      }
   }

   public Class<ControlChairBlockEntity> getBlockEntityClass() {
      return ControlChairBlockEntity.class;
   }

   public BlockEntityType<? extends ControlChairBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends ControlChairBlockEntity>)ControlCraftBlockEntities.CONTROL_CHAIR_BLOCKENTITY.get();
   }
}
