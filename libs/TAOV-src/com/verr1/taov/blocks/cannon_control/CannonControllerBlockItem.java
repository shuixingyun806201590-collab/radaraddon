package com.verr1.taov.blocks.cannon_control;

import com.verr1.controlcraft.ControlCraftServer;
import com.verr1.controlcraft.foundation.BlockEntityGetter;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.blocks.ILinkController;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.cannon_control.cannon_mount.CannonMountBlock;

public class CannonControllerBlockItem extends BlockItem {
   public CannonControllerBlockItem(Block p_40565_, Properties p_40566_) {
      super(p_40565_, p_40566_);
   }

   @NotNull
   public InteractionResult m_6225_(UseOnContext ctx) {
      Level world = ctx.m_43725_();
      BlockPos pos = ctx.m_8083_();
      Player player = ctx.m_43723_();
      if (world.f_46443_) {
         return InteractionResult.SUCCESS;
      } else if (world.m_8055_(pos).m_60734_() instanceof CannonMountBlock) {
         ListTag selectedPositions = ctx.m_43722_().m_41784_().m_128437_("SelectedPositions", 10);
         int size = selectedPositions.size();
         if (size >= 20) {
            return InteractionResult.PASS;
         } else {
            selectedPositions.add(size, SerializeUtils.BLOCK_POS.serialize(pos));
            ctx.m_43722_().m_41784_().m_128365_("SelectedPositions", selectedPositions);
            Optional.ofNullable(player).ifPresent(p -> p.m_213846_(Component.m_237113_("link with: " + pos.m_123344_())));
            return InteractionResult.SUCCESS;
         }
      } else {
         return super.m_6225_(ctx);
      }
   }

   public InteractionResultHolder<ItemStack> m_7203_(Level world, Player player, InteractionHand hand) {
      ItemStack stack = player.m_21120_(InteractionHand.MAIN_HAND);
      if (player.m_6144_() && stack.m_41784_().m_128441_("SelectedPositions")) {
         stack.m_41784_().m_128473_("SelectedPositions");
         player.m_213846_(Component.m_237113_("cleared"));
      }

      return super.m_7203_(world, player, hand);
   }

   protected boolean m_7274_(@NotNull BlockPos pos, @NotNull Level level, @Nullable Player p_40599_, ItemStack itemStack, @NotNull BlockState p_40601_) {
      if (level.f_46443_) {
         return super.m_7274_(pos, level, p_40599_, itemStack, p_40601_);
      } else {
         ListTag selectedPositions = itemStack.m_41784_().m_128437_("SelectedPositions", 10);
         List<BlockPos> positions = selectedPositions.stream().map(tag -> (BlockPos)SerializeUtils.BLOCK_POS.deserialize((CompoundTag)tag)).toList();
         Runnable updateTask = () -> BlockEntityGetter.getLevelBlockEntityAt(level, pos, ILinkController.class).ifPresent(c -> positions.forEach(c::add));
         itemStack.m_41784_().m_128473_("SelectedPositions");
         ControlCraftServer.SERVER_EXECUTOR.executeLater(updateTask, 2);
         return super.m_7274_(pos, level, p_40599_, itemStack, p_40601_);
      }
   }
}
