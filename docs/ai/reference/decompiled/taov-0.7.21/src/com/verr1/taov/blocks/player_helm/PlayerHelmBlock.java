package com.verr1.taov.blocks.player_helm;

import com.simibubi.create.foundation.block.IBE;
import com.simibubi.create.foundation.gui.ScreenOpener;
import com.verr1.taov.blocks.ScreenBlock;
import com.verr1.taov.foundation.ui.TaovUI;
import com.verr1.taov.index.blocks.TaovMainBlockEntities;
import com.verr1.taov.items.player_helm.PlayerHelmCommandItem;
import com.verr1.taov.items.player_helm.PlayerHelmUpdateItem;
import com.verr1.taov.util.TaovBlockInteractionUtil;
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

public class PlayerHelmBlock extends HorizontalDirectionalBlock implements ScreenBlock, IBE<PlayerHelmBlockEntity> {
   public static final String ID = "player_helm";
   private boolean prevForward = false;
   private boolean prevBack = false;
   private double lastUp = 0.0;

   public PlayerHelmBlock(Properties properties) {
      super(properties);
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
      if (hit.m_82434_() == state.m_61143_(f_54117_)) {
         Vec3 hitVec = hit.m_82450_();
         Vec3 relativeHitVec = new Vec3(
            hitVec.f_82479_ - (double)pos.m_123341_(), hitVec.f_82480_ - (double)pos.m_123342_(), hitVec.f_82481_ - (double)pos.m_123343_()
         );
         Vec3 rotHitVec = TaovBlockInteractionUtil.rotateHitVec(relativeHitVec, (Direction)state.m_61143_(f_54117_));
         PlayerHelmBlockEntity be = (PlayerHelmBlockEntity)worldIn.m_7702_(pos);
         if (be.getCommandCooldown() > 0) {
            return ScreenBlock.super.onUse(state, worldIn, pos, player, handIn, hit);
         }

         ItemStack stack = player.m_21120_(handIn);
         if (rotHitVec.m_7096_() < 0.1875) {
            if (stack.m_41619_()) {
               player.m_21008_(handIn, be.extractItem());
            } else if (stack.m_41720_() instanceof PlayerHelmUpdateItem upgradeItem) {
               be.insertItem(stack.m_41777_());
               stack.m_41774_(1);
            }

            return InteractionResult.SUCCESS;
         }

         if (rotHitVec.m_7096_() > 0.8125) {
            if (stack.m_41619_()) {
               player.m_21008_(handIn, be.extractItem(1));
            } else if (stack.m_41720_() instanceof PlayerHelmCommandItem phci) {
               be.insertItem(stack.m_41777_(), 1);
               stack.m_41774_(1);
            }

            return InteractionResult.SUCCESS;
         }
      }

      return ScreenBlock.super.onUse(state, worldIn, pos, player, handIn, hit);
   }

   protected void m_7926_(Builder<Block, BlockState> context) {
      context.m_61104_(new Property[]{f_54117_});
   }

   @Nullable
   public BlockState m_5573_(BlockPlaceContext context) {
      return (BlockState)super.m_5573_(context).m_61124_(f_54117_, context.m_8125_().m_122424_());
   }

   public void m_6861_(BlockState state, Level level, BlockPos pos, Block neighborBlock, BlockPos neighborPos, boolean isMoving) {
      super.m_6861_(state, level, pos, neighborBlock, neighborPos, isMoving);
      if (!level.m_5776_()) {
         if (level.m_7702_(pos) instanceof PlayerHelmBlockEntity phbe) {
            Direction forwardDirection = (Direction)state.m_61143_(f_54117_);
            Direction backwardDirection = forwardDirection.m_122424_();
            Direction leftDirection = forwardDirection.m_122428_();
            Direction rightDirection = forwardDirection.m_122427_();
            Direction upDirection = Direction.UP;
            double forwardIn = (double)level.m_277185_(pos.m_121945_(forwardDirection), forwardDirection);
            double backwardIn = (double)level.m_277185_(pos.m_121945_(backwardDirection), backwardDirection);
            double leftIn = (double)level.m_277185_(pos.m_121945_(leftDirection), leftDirection);
            double rightIn = (double)level.m_277185_(pos.m_121945_(rightDirection), rightDirection);
            double upIn = (double)level.m_277185_(pos.m_121945_(upDirection), upDirection);
            double pivotOut = (-rightIn + leftIn) / 15.0;
            phbe.setHelmPivotOutput(pivotOut);
            if (phbe.thrustShiftMode()) {
               boolean forwardPressed = forwardIn > 0.0;
               boolean backwardPressed = backwardIn > 0.0;
               if (forwardPressed && !this.prevForward) {
                  phbe.setHelmThrustOutput(phbe.gearUp());
               } else if (backwardPressed && !this.prevBack) {
                  phbe.setHelmThrustOutput(phbe.gearDown());
               }

               this.prevForward = forwardPressed;
               this.prevBack = backwardPressed;
            } else {
               double thrustOut = (forwardIn - backwardIn / 4.0) / 15.0;
               phbe.setHelmThrustOutput(thrustOut);
            }

            if (upIn > 3.0 && this.lastUp < 3.0) {
               phbe.activateCommand();
            }

            this.lastUp = upIn;
         }
      }
   }

   public void m_6810_(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
      if (level.m_7702_(pos) instanceof PlayerHelmBlockEntity phbe) {
         phbe.executeOnRemove();
      }

      super.m_6810_(state, level, pos, newState, isMoving);
   }

   public Class<PlayerHelmBlockEntity> getBlockEntityClass() {
      return PlayerHelmBlockEntity.class;
   }

   public BlockEntityType<? extends PlayerHelmBlockEntity> getBlockEntityType() {
      return (BlockEntityType<? extends PlayerHelmBlockEntity>)TaovMainBlockEntities.PLAYER_HELM.get();
   }

   @OnlyIn(Dist.CLIENT)
   @Override
   public void displayScreen(BlockPos p) {
      ScreenOpener.open(TaovUI.createPlayerHelmScreen(p));
   }
}
