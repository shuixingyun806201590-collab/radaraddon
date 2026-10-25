package com.verr1.taov.blocks.schematic_cannon;

import com.simibubi.create.foundation.block.IBE;
import com.verr1.taov.blocks.ScreenBlock;
import com.verr1.taov.index.blocks.TaovMainBlockEntities;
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
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class SchematicCannonBlock extends HorizontalDirectionalBlock implements ScreenBlock, IBE<SchematicCannonBlockEntity> {
   public static final String ID = "schematic_cannon";
   public static final BooleanProperty POWERED = BlockStateProperties.f_61448_;

   public SchematicCannonBlock(Properties p_54120_) {
      super(p_54120_);
      this.m_49959_((BlockState)this.m_49966_().m_61124_(POWERED, false));
   }

   protected void m_7926_(Builder<Block, BlockState> builder) {
      builder.m_61104_(new Property[]{f_54117_, POWERED});
   }

   public void m_6861_(
      @NotNull BlockState state, @NotNull Level level, @NotNull BlockPos pos, @NotNull Block block, @NotNull BlockPos fromPos, boolean isMoving
   ) {
      if (!level.f_46443_) {
         boolean powered = level.m_276867_(pos);
         if (powered != (Boolean)state.m_61143_(POWERED)) {
            level.m_7731_(pos, (BlockState)state.m_61124_(POWERED, powered), 3);
            if (powered) {
               this.withBlockEntityDo(level, pos, SchematicCannonBlockEntity::startManualRoutine);
            }
         }
      }
   }

   @OnlyIn(Dist.CLIENT)
   @Override
   public void displayScreen(BlockPos p) {
   }

   @Nullable
   public BlockState m_5573_(BlockPlaceContext context) {
      return (BlockState)super.m_5573_(context).m_61124_(f_54117_, context.m_8125_().m_122424_());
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
      return super.m_6227_(state, worldIn, pos, player, handIn, hit);
   }

   public Class<SchematicCannonBlockEntity> getBlockEntityClass() {
      return SchematicCannonBlockEntity.class;
   }

   public BlockEntityType<? extends SchematicCannonBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends SchematicCannonBlockEntity>)TaovMainBlockEntities.SCHEMATIC_CANNON.get();
   }
}
