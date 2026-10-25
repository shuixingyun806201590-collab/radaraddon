package com.verr1.controlcraft.content.blocks.spinalyzer;

import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.simibubi.create.foundation.block.IBE;
import com.verr1.controlcraft.registry.ControlCraftBlockEntities;
import com.verr1.controlcraft.registry.ControlCraftShapes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.StateDefinition.Builder;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

public class SpinalyzerBlock extends DirectionalBlock implements IBE<SpinalyzerBlockEntity>, IWrenchable {
   public static final String ID = "spinalyzer";

   public SpinalyzerBlock(Properties p_52591_) {
      super(p_52591_);
   }

   public BlockState m_5573_(BlockPlaceContext context) {
      Direction facing = context.m_43719_();
      return (BlockState)this.m_49966_().m_61124_(f_52588_, context.m_43719_());
   }

   public void m_7926_(Builder<Block, BlockState> builder) {
      builder.m_61104_(new Property[]{f_52588_});
      super.m_7926_(builder);
   }

   public VoxelShape m_5940_(BlockState state, BlockGetter worldIn, BlockPos pos, CollisionContext context) {
      return ControlCraftShapes.HALF_BOX_BASE.get((Direction)state.m_61143_(f_52588_));
   }

   public InteractionResult m_6227_(BlockState state, Level worldIn, BlockPos pos, Player player, InteractionHand handIn, BlockHitResult hit) {
      if (worldIn.f_46443_) {
         DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> {
            });
      }

      return InteractionResult.PASS;
   }

   public Class<SpinalyzerBlockEntity> getBlockEntityClass() {
      return SpinalyzerBlockEntity.class;
   }

   public BlockEntityType<? extends SpinalyzerBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends SpinalyzerBlockEntity>)ControlCraftBlockEntities.SPINALYZER_BLOCKENTITY.get();
   }
}
