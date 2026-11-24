package com.verr1.taov.blocks.loader;

import com.verr1.taov.events.game_events.EventListener;
import com.verr1.taov.events.game_events.ReloadRequestEvent;
import java.util.function.Predicate;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.items.IItemHandler;
import org.jetbrains.annotations.Nullable;

public interface ReloadSrc {
   @Nullable
   IItemHandler getReloadSourceHandler();

   default boolean canBeExtracted() {
      return this.getReloadSourceHandler() != null;
   }

   default int getReloadSourceCooldown(ReloadTransferContext context) {
      return ReloadCooldowns.getSourceCooldown(context);
   }

   @EventListener
   default void taov$requestReloadSourceCandidate(ReloadRequestEvent event) {
      if (this instanceof BlockEntity blockEntity) {
         if (blockEntity.m_58904_() != null && blockEntity.m_58904_() == event.reloader().m_58904_()) {
            event.requestSource(blockEntity.m_58899_());
         }
      }
   }

   default ItemStack extractFirstForReload(Predicate<ItemStack> predicate, int maxAmount, boolean simulate) {
      IItemHandler handler = this.getReloadSourceHandler();
      if (handler != null && this.canBeExtracted()) {
         int amount = Math.max(1, maxAmount);

         for (int slot = 0; slot < handler.getSlots(); slot++) {
            ItemStack inSlot = handler.getStackInSlot(slot);
            if (!inSlot.m_41619_() && predicate.test(inSlot)) {
               ItemStack extracted = handler.extractItem(slot, Math.min(amount, inSlot.m_41613_()), simulate);
               if (!extracted.m_41619_()) {
                  return extracted;
               }
            }
         }

         return ItemStack.f_41583_;
      } else {
         return ItemStack.f_41583_;
      }
   }

   default void returnReloadItem(ItemStack stack) {
      if (!stack.m_41619_()) {
         IItemHandler handler = this.getReloadSourceHandler();
         if (handler != null) {
            ItemStack remaining = stack.m_41777_();

            for (int slot = 0; slot < handler.getSlots() && !remaining.m_41619_(); slot++) {
               remaining = handler.insertItem(slot, remaining, false);
            }
         }
      }
   }
}
