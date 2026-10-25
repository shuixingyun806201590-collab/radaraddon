package com.verr1.controlcraft.content.blocks.anchor;

import com.simibubi.create.foundation.block.IBE;
import com.simibubi.create.foundation.gui.ScreenOpener;
import com.verr1.controlcraft.content.gui.factory.GenericUIFactory;
import com.verr1.controlcraft.registry.ControlCraftBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.StateDefinition.Builder;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.jetbrains.annotations.Nullable;

public class AnchorBlock extends DirectionalBlock implements IBE<AnchorBlockEntity> {
   public static final String ID = "anchor";

   public AnchorBlock(Properties properties) {
      super(properties);
   }

   protected void m_7926_(Builder<Block, BlockState> builder) {
      builder.m_61104_(new Property[]{f_52588_});
      super.m_7926_(builder);
   }

   @Nullable
   public BlockState m_5573_(BlockPlaceContext context) {
      Direction facing = context.m_43719_();
      return (BlockState)this.m_49966_().m_61124_(f_52588_, context.m_43719_());
   }

   @OnlyIn(Dist.CLIENT)
   public void displayScreen(BlockPos p) {
      ScreenOpener.open(GenericUIFactory.createAnchorScreen(p));
   }

   public InteractionResult m_6227_(BlockState state, Level worldIn, BlockPos pos, Player player, InteractionHand handIn, BlockHitResult hit) {
      if (worldIn.f_46443_ && handIn == InteractionHand.MAIN_HAND && player.m_21120_(InteractionHand.MAIN_HAND).m_41619_() && !player.m_6144_()) {
         this.displayScreen(pos);
         return InteractionResult.SUCCESS;
      } else {
         if (player.m_21120_(InteractionHand.MAIN_HAND).m_41619_()) {
         }

         return InteractionResult.PASS;
      }
   }

   public Class<AnchorBlockEntity> getBlockEntityClass() {
      return AnchorBlockEntity.class;
   }

   public BlockEntityType<? extends AnchorBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends AnchorBlockEntity>)ControlCraftBlockEntities.ANCHOR_BLOCKENTITY.get();
   }
}
