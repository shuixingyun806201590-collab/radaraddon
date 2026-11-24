package com.verr1.taov.unstable.blocks.explosive;

import com.verr1.controlcraft.content.compact.createbigcannons.CreateBigCannonsCompact;
import com.verr1.controlcraft.foundation.api.common.ISignalHandler;
import com.verr1.controlcraft.foundation.data.WorldBlockPos;
import com.verr1.controlcraft.utils.VSGetterUtils;
import com.verr1.taov.unstable.AIServer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.Level.ExplosionInteraction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.StateDefinition.Builder;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3dc;
import org.valkyrienskies.core.api.ships.Ship;

public class ExplosiveBlock extends DirectionalBlock implements ISignalHandler {
   public static final String ID = "ai_explosive";

   public ExplosiveBlock(Properties p_49795_) {
      super(p_49795_.m_222994_());
   }

   protected void m_7926_(Builder<Block, BlockState> builder) {
      super.m_7926_(builder);
      builder.m_61104_(new Property[]{f_52588_});
   }

   @OnlyIn(Dist.CLIENT)
   public void displayScreen(BlockPos p) {
   }

   public void m_6861_(BlockState state, Level worldIn, BlockPos pos, Block blockIn, BlockPos fromPos, boolean isMoving) {
      super.onNeighborChanged(state, worldIn, pos, blockIn, fromPos, isMoving);
   }

   @NotNull
   public InteractionResult m_6227_(BlockState state, Level worldIn, BlockPos pos, Player player, InteractionHand handIn, BlockHitResult hit) {
      if (worldIn.f_46443_ && handIn == InteractionHand.MAIN_HAND && player.m_21120_(InteractionHand.MAIN_HAND).m_41619_() && !player.m_6144_()) {
         this.displayScreen(pos);
         return InteractionResult.SUCCESS;
      } else {
         return InteractionResult.PASS;
      }
   }

   public void onBlockExploded(BlockState state, Level level, BlockPos pos, Explosion explosion) {
      super.onBlockExploded(state, level, pos, explosion);
      detonate(level, pos);
   }

   public BlockState m_5573_(BlockPlaceContext context) {
      return (BlockState)this.m_49966_().m_61124_(f_52588_, context.m_43719_());
   }

   public static void detonate(Level level, BlockPos pos) {
      Vector3dc actual = VSGetterUtils.getAbsolutePosition(WorldBlockPos.of(level, pos));
      CreateBigCannonsCompact.createExplosion(level, actual.x(), actual.y(), actual.z(), 16.0, false, ExplosionInteraction.BLOCK);
      level.m_7731_(pos, Blocks.f_50016_.m_49966_(), 3);
   }

   public void accept(Level level, BlockState state, BlockPos pos, Direction direction, int strength) {
      if (!level.f_46443_) {
         Ship s = (Ship)VSGetterUtils.getShip(level, pos).orElse(null);
         long id = s == null ? -1L : s.getId();
         boolean doNot = AIServer.MANAGER.isInPool(id);
         if (!doNot && strength > 0) {
            detonate(level, pos);
         }
      }
   }
}
