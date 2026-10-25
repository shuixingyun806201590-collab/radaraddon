package com.verr1.taov.blocks.loader;

import com.verr1.taov.events.game_events.EventListener;
import com.verr1.taov.events.game_events.ReloadRequestEvent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.items.IItemHandler;
import org.jetbrains.annotations.Nullable;

public interface ReloadDest {
   boolean canBeReloaded();

   @Nullable
   IItemHandler getReloadDestHandler();

   default int getReloadDestinationCooldown(ReloadTransferContext context) {
      return ReloadCooldowns.getDestCooldown(context);
   }

   @EventListener
   default void requestReloadDestinationCandidate(ReloadRequestEvent event) {
      if (this instanceof BlockEntity blockEntity) {
         if (blockEntity.m_58904_() != null && blockEntity.m_58904_() == event.reloader().m_58904_()) {
            event.requestDestination(blockEntity.m_58899_());
         }
      }
   }

   default boolean canAcceptReload(ItemStack stack) {
      if (!stack.m_41619_() && this.canBeReloaded()) {
         ItemStack remainder = this.insertReload(stack.m_41777_(), true);
         return remainder.m_41613_() < stack.m_41613_();
      } else {
         return false;
      }
   }

   default ItemStack insertReload(ItemStack stack, boolean simulate) {
      IItemHandler handler = this.getReloadDestHandler();
      if (handler != null && !stack.m_41619_() && this.canBeReloaded()) {
         ItemStack remaining = stack.m_41777_();

         for (int slot = 0; slot < handler.getSlots() && !remaining.m_41619_(); slot++) {
            remaining = handler.insertItem(slot, remaining, simulate);
         }

         return remaining;
      } else {
         return stack;
      }
   }
}
