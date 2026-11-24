package com.verr1.taov.blocks.safe_harbor;

import com.simibubi.create.foundation.block.IBE;
import com.verr1.taov.blocks.ScreenBlock;
import com.verr1.taov.foundation.data.TaovSafeSpotStorage;
import com.verr1.taov.index.TaovShapes;
import com.verr1.taov.index.blocks.TaovMainBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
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
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class SafeHarborBlock extends HorizontalDirectionalBlock implements ScreenBlock, IBE<SafeHarborBlockEntity> {
   public static final String ID = "safe_harbor";

   public SafeHarborBlock(Properties p_52591_) {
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
      if (!worldIn.f_46443_ && player instanceof ServerPlayer sp && worldIn.m_7702_(pos) instanceof SafeHarborBlockEntity be) {
         be.refreshOnDayChange();
         be.openScreen(sp);
      }

      return InteractionResult.SUCCESS;
   }

   protected void m_7926_(Builder<Block, BlockState> context) {
      context.m_61104_(new Property[]{f_54117_});
   }

   public void m_6807_(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
      super.m_6807_(state, level, pos, newState, isMoving);
   }

   public void m_6810_(BlockState oldState, Level level, BlockPos pos, BlockState newState, boolean p_60519_) {
      TaovSafeSpotStorage storage = TaovSafeSpotStorage.get((ServerLevel)level);
      storage.remove(pos);
      super.m_6810_(oldState, level, pos, newState, p_60519_);
   }

   public VoxelShape m_5940_(@NotNull BlockState state, @NotNull BlockGetter p_60556_, @NotNull BlockPos p_60557_, @NotNull CollisionContext p_60558_) {
      return TaovShapes.SAFE_HARBOR_SHAPE.get(((Direction)state.m_61143_(f_54117_)).m_122424_());
   }

   @Nullable
   public BlockState m_5573_(BlockPlaceContext context) {
      return (BlockState)super.m_5573_(context).m_61124_(f_54117_, context.m_8125_().m_122424_());
   }

   @OnlyIn(Dist.CLIENT)
   @Override
   public void displayScreen(BlockPos p) {
   }

   public Class<SafeHarborBlockEntity> getBlockEntityClass() {
      return SafeHarborBlockEntity.class;
   }

   public BlockEntityType<? extends SafeHarborBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends SafeHarborBlockEntity>)TaovMainBlockEntities.SAFE_HARBOR.get();
   }
}
