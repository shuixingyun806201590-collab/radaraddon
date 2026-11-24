package com.verr1.taov.items.loader;

import com.simibubi.create.foundation.item.TooltipHelper.Palette;
import com.verr1.taov.blocks.loader.ReloadCapabilityAdapters;
import com.verr1.taov.blocks.loader.ReloadLinkState;
import com.verr1.taov.blocks.loader.ReloadLoaderBlockEntity;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class ReloadLinkerItem extends ReloadLoaderBoundItem {
   public ReloadLinkerItem(Properties properties) {
      super(properties);
   }

   @NotNull
   public Component m_7626_(@NotNull ItemStack stack) {
      return Component.m_237113_("Reload Loader Linker");
   }

   public void m_7373_(@NotNull ItemStack stack, @Nullable Level level, @NotNull List<Component> tooltip, @NotNull TooltipFlag flag) {
      Palette palette = Palette.STANDARD_CREATE;
      tooltip.add(Component.m_237113_("Right-click a Reload Loader to bind this tool.").m_130948_(palette.primary()));
      tooltip.add(Component.m_237113_("Then right-click a valid target to cycle source / destination / both.").m_130948_(palette.highlight()));
      ReloadLoaderBoundItem.BoundLoader boundLoader = this.readBoundLoader(stack);
      if (boundLoader == null) {
         tooltip.add(Component.m_237113_("No Reload Loader selected").m_130940_(ChatFormatting.DARK_GRAY));
      } else {
         tooltip.add(Component.m_237113_("Bound: " + boundLoader.dimensionId() + " @ " + boundLoader.pos().m_123344_()).m_130940_(ChatFormatting.GRAY));
      }
   }

   @NotNull
   public InteractionResult m_6225_(UseOnContext context) {
      Level level = context.m_43725_();
      if (level.m_5776_()) {
         return InteractionResult.SUCCESS;
      } else {
         Player player = context.m_43723_();
         if (player == null) {
            return InteractionResult.PASS;
         } else {
            ItemStack stack = context.m_43722_();
            BlockPos clickedPos = context.m_8083_();
            BlockEntity clickedBe = level.m_7702_(clickedPos);
            if (clickedBe instanceof ReloadLoaderBlockEntity loader) {
               this.bind(stack, (ServerLevel)level, loader.m_58899_());
               player.m_213846_(Component.m_237113_("Reload Loader linker bound to " + loader.m_58899_().m_123344_()));
               return InteractionResult.SUCCESS;
            } else {
               ReloadLoaderBoundItem.BoundLoader selection = this.resolveBoundLoader(stack, player);
               if (selection == null) {
                  player.m_213846_(Component.m_237113_("Bind this tool to a Reload Loader first."));
                  return InteractionResult.SUCCESS;
               } else if (selection.level() != level) {
                  player.m_213846_(Component.m_237113_("Selected Reload Loader is in another dimension. Rebind it here first."));
                  return InteractionResult.SUCCESS;
               } else {
                  boolean canSource = ReloadCapabilityAdapters.wrapSource(clickedBe) != null;
                  boolean canDestination = ReloadCapabilityAdapters.wrapDestination(clickedBe) != null;
                  if (!canSource && !canDestination) {
                     player.m_213846_(Component.m_237113_("No valid reload source or destination found at " + clickedPos.m_123344_()));
                     return InteractionResult.SUCCESS;
                  } else {
                     ReloadLinkState state = selection.loader().cycleConfiguredPosition(clickedPos, canSource, canDestination);
                     player.m_213846_(Component.m_237113_(describeState(clickedPos, state)));
                     return InteractionResult.SUCCESS;
                  }
               }
            }
         }
      }
   }

   @NotNull
   public InteractionResultHolder<ItemStack> m_7203_(@NotNull Level level, @NotNull Player player, @NotNull InteractionHand hand) {
      ItemStack stack = player.m_21120_(hand);
      if (!level.m_5776_() && player.m_6144_() && this.readBoundLoader(stack) != null) {
         this.clearBinding(stack);
         player.m_213846_(Component.m_237113_("Reload Loader linker binding cleared."));
         return InteractionResultHolder.m_19090_(stack);
      } else {
         return InteractionResultHolder.m_19098_(stack);
      }
   }

   private static String describeState(BlockPos pos, ReloadLinkState state) {
      return switch (state) {
         case NONE -> "Reload link cleared: " + pos.m_123344_();
         case SOURCE -> "Configured as reload source: " + pos.m_123344_();
         case DESTINATION -> "Configured as reload destination: " + pos.m_123344_();
         case BOTH -> "Configured as reload source and destination: " + pos.m_123344_();
      };
   }
}
