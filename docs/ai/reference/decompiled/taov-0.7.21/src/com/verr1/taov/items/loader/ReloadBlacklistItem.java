package com.verr1.taov.items.loader;

import com.simibubi.create.foundation.item.TooltipHelper.Palette;
import com.verr1.taov.blocks.loader.ReloadCapabilityAdapters;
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

public class ReloadBlacklistItem extends ReloadLoaderBoundItem {
   private final ReloadBlacklistItem.BlacklistKind kind;

   public ReloadBlacklistItem(Properties properties, ReloadBlacklistItem.BlacklistKind kind) {
      super(properties);
      this.kind = kind;
   }

   @NotNull
   public Component m_7626_(@NotNull ItemStack stack) {
      return Component.m_237113_(this.kind.displayName());
   }

   public void m_7373_(@NotNull ItemStack stack, @Nullable Level level, @NotNull List<Component> tooltip, @NotNull TooltipFlag flag) {
      Palette palette = Palette.STANDARD_CREATE;
      tooltip.add(Component.m_237113_("Right-click a Reload Loader to bind this tool.").m_130948_(palette.primary()));
      tooltip.add(
         Component.m_237113_("Then right-click a valid " + this.kind.targetName() + " to blacklist it in nearest mode.").m_130948_(palette.highlight())
      );
      tooltip.add(Component.m_237113_("Shift-right-click a Reload Loader to clear that blacklist.").m_130940_(ChatFormatting.GRAY));
      tooltip.add(Component.m_237113_("Shift-right-click a position to remove it from the blacklist.").m_130940_(ChatFormatting.GRAY));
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
               if (player.m_6144_()) {
                  boolean cleared = this.kind == ReloadBlacklistItem.BlacklistKind.SOURCE
                     ? loader.clearNearestSourceBlacklist()
                     : loader.clearNearestDestinationBlacklist();
                  player.m_213846_(
                     Component.m_237113_(
                        cleared ? "Cleared " + this.kind.targetName() + " blacklist." : "No " + this.kind.targetName() + " blacklist entries to clear."
                     )
                  );
                  return InteractionResult.SUCCESS;
               } else {
                  this.bind(stack, (ServerLevel)level, loader.m_58899_());
                  player.m_213846_(Component.m_237113_(this.kind.displayName() + " bound to Reload Loader at " + loader.m_58899_().m_123344_()));
                  return InteractionResult.SUCCESS;
               }
            } else {
               ReloadLoaderBoundItem.BoundLoader selection = this.resolveBoundLoader(stack, player);
               if (selection == null) {
                  player.m_213846_(Component.m_237113_("Bind this tool to a Reload Loader first."));
                  return InteractionResult.SUCCESS;
               } else if (selection.level() != level) {
                  player.m_213846_(Component.m_237113_("Selected Reload Loader is in another dimension. Rebind it here first."));
                  return InteractionResult.SUCCESS;
               } else if (player.m_6144_()) {
                  boolean removed = this.kind == ReloadBlacklistItem.BlacklistKind.SOURCE
                     ? selection.loader().removeNearestSourceBlacklist(clickedPos)
                     : selection.loader().removeNearestDestinationBlacklist(clickedPos);
                  player.m_213846_(
                     Component.m_237113_(
                        removed
                           ? "Removed " + clickedPos.m_123344_() + " from " + this.kind.targetName() + " blacklist."
                           : clickedPos.m_123344_() + " is not in the " + this.kind.targetName() + " blacklist."
                     )
                  );
                  return InteractionResult.SUCCESS;
               } else {
                  boolean valid = this.kind == ReloadBlacklistItem.BlacklistKind.SOURCE
                     ? ReloadCapabilityAdapters.wrapSource(clickedBe) != null
                     : ReloadCapabilityAdapters.wrapDestination(clickedBe) != null;
                  if (!valid) {
                     player.m_213846_(Component.m_237113_("No valid reload " + this.kind.targetName() + " found at " + clickedPos.m_123344_()));
                     return InteractionResult.SUCCESS;
                  } else {
                     boolean added = this.kind == ReloadBlacklistItem.BlacklistKind.SOURCE
                        ? selection.loader().addNearestSourceBlacklist(clickedPos)
                        : selection.loader().addNearestDestinationBlacklist(clickedPos);
                     if (added) {
                        player.m_213846_(Component.m_237113_("Blacklisted " + this.kind.targetName() + " at " + clickedPos.m_123344_()));
                     } else {
                        player.m_213846_(Component.m_237113_(clickedPos.m_123344_() + " is already blacklisted."));
                     }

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
         player.m_213846_(Component.m_237113_("Reload Loader binding cleared."));
         return InteractionResultHolder.m_19090_(stack);
      } else {
         return InteractionResultHolder.m_19098_(stack);
      }
   }

   public static enum BlacklistKind {
      SOURCE("Reload Source Blacklist", "source"),
      DESTINATION("Reload Destination Blacklist", "destination");

      private final String displayName;
      private final String targetName;

      private BlacklistKind(String displayName, String targetName) {
         this.displayName = displayName;
         this.targetName = targetName;
      }

      public String displayName() {
         return this.displayName;
      }

      public String targetName() {
         return this.targetName;
      }
   }
}
