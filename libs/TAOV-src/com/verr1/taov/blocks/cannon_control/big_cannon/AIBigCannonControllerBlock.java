package com.verr1.taov.blocks.cannon_control.big_cannon;

import com.simibubi.create.foundation.block.IBE;
import com.simibubi.create.foundation.gui.ScreenOpener;
import com.verr1.taov.blocks.ScreenBlock;
import com.verr1.taov.foundation.ui.TaovUI;
import com.verr1.taov.index.blocks.TaovAIBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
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
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class AIBigCannonControllerBlock extends HorizontalDirectionalBlock implements ScreenBlock, IBE<AIBigCannonControllerBlockEntity> {
   public static final String ID = "ai_big_cannon_controller";

   public AIBigCannonControllerBlock(Properties p_54120_) {
      super(p_54120_);
   }

   @OnlyIn(Dist.CLIENT)
   @Override
   public void displayScreen(BlockPos p) {
      ScreenOpener.open(TaovUI.createCannonControllerScreen(p));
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
      if (!player.m_7500_()) {
         return InteractionResult.PASS;
      } else if (!player.m_6144_() && hit.m_82434_() == ((Direction)state.m_61143_(f_54117_)).m_122424_()) {
         ItemStack stack = player.m_21120_(handIn);
         Vec3 hitVec = hit.m_82450_();
         Vec3 relativeHitVec = new Vec3(
            hitVec.f_82479_ - (double)pos.m_123341_(), hitVec.f_82480_ - (double)pos.m_123342_(), hitVec.f_82481_ - (double)pos.m_123343_()
         );
         Vec3 rotHitVec = rotateHitVec(relativeHitVec, ((Direction)state.m_61143_(f_54117_)).m_122424_());
         AIBigCannonControllerBlockEntity be = (AIBigCannonControllerBlockEntity)worldIn.m_7702_(pos);
         if (be != null) {
            if (rotHitVec.f_82479_ < 0.5) {
               if (stack.m_41619_()) {
                  be.clearItem(0);
               } else {
                  be.insertItem(stack, 0);
               }
            } else if (rotHitVec.f_82479_ > 0.5) {
               if (stack.m_41619_()) {
                  be.clearItem(1);
               } else {
                  be.insertItem(stack, 1);
               }
            }
         }

         return InteractionResult.SUCCESS;
      } else {
         return ScreenBlock.super.onUse(state, worldIn, pos, player, handIn, hit);
      }
   }

   public static Vec3 rotateHitVec(Vec3 local, Direction facing) {
      Vec3 hitVec = new Vec3(local.f_82479_, local.f_82480_, 0.0);
      switch (facing) {
         case NORTH:
            hitVec = new Vec3(1.0 - local.f_82479_, local.f_82480_, 0.0);
            break;
         case EAST:
            hitVec = new Vec3(1.0 - local.f_82481_, local.f_82480_, 0.0);
         case SOUTH:
         default:
            break;
         case WEST:
            hitVec = new Vec3(local.f_82481_, local.f_82480_, 0.0);
      }

      return hitVec;
   }

   protected void m_7926_(Builder<Block, BlockState> context) {
      context.m_61104_(new Property[]{f_54117_});
   }

   public Class<AIBigCannonControllerBlockEntity> getBlockEntityClass() {
      return AIBigCannonControllerBlockEntity.class;
   }

   @Nullable
   public BlockState m_5573_(BlockPlaceContext context) {
      return (BlockState)super.m_5573_(context).m_61124_(f_54117_, context.m_8125_().m_122424_());
   }

   public BlockEntityType<? extends AIBigCannonControllerBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends AIBigCannonControllerBlockEntity>)TaovAIBlockEntities.AI_CANNON_CONTROLLER.get();
   }
}
