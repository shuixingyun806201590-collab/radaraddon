package com.verr1.taov.blocks.harbor_office;

import com.simibubi.create.foundation.block.IBE;
import com.verr1.taov.blocks.ScreenBlock;
import com.verr1.taov.foundation.data.islands.TaovIslandStatsStorage;
import com.verr1.taov.index.blocks.TaovMainBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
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
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class HarborOfficeBlock extends HorizontalDirectionalBlock implements ScreenBlock, IBE<HarborOfficeBlockEntity> {
   public static final String ID = "harbor_office";

   public HarborOfficeBlock(Properties p_52591_) {
      super(p_52591_);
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
      return ScreenBlock.super.onUse(state, worldIn, pos, player, handIn, hit);
   }

   protected void m_7926_(Builder<Block, BlockState> context) {
      context.m_61104_(new Property[]{f_54117_});
   }

   public void m_6810_(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
      super.m_6810_(state, level, pos, newState, isMoving);
      if (!level.f_46443_) {
         TaovIslandStatsStorage storage = TaovIslandStatsStorage.get((ServerLevel)level);
         storage.remove(pos.m_121878_());
      }
   }

   @Nullable
   public BlockState m_5573_(BlockPlaceContext context) {
      return (BlockState)super.m_5573_(context).m_61124_(f_54117_, context.m_8125_().m_122424_());
   }

   @OnlyIn(Dist.CLIENT)
   @Override
   public void displayScreen(BlockPos p) {
   }

   public Class<HarborOfficeBlockEntity> getBlockEntityClass() {
      return HarborOfficeBlockEntity.class;
   }

   public BlockEntityType<? extends HarborOfficeBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends HarborOfficeBlockEntity>)TaovMainBlockEntities.HARBOR_OFFICE.get();
   }
}
