package com.verr1.taov.blocks.schematic_anchor;

import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.ItemStackHandler;
import org.jetbrains.annotations.NotNull;

public abstract class SimpleInventory extends ItemStackHandler implements Container {
   protected SimpleInventory(int size) {
      super(size);
   }

   public int m_6643_() {
      return this.getSlots();
   }

   public boolean m_7983_() {
      return this.stacks.stream().allMatch(ItemStack::m_41619_);
   }

   @NotNull
   public ItemStack m_8020_(int slot) {
      return slot >= 0 && slot < this.getSlots() ? this.getStackInSlot(slot) : ItemStack.f_41583_;
   }

   @NotNull
   public ItemStack m_7407_(int slot, int amount) {
      if (slot >= 0 && slot < this.getSlots()) {
         ItemStack stackInSlot = this.getStackInSlot(slot);
         if (stackInSlot.m_41619_()) {
            return ItemStack.f_41583_;
         } else {
            int count = stackInSlot.m_41613_();
            int toRemove = Math.min(amount, count);
            ItemStack removedStack = stackInSlot.m_41777_();
            removedStack.m_41764_(toRemove);
            stackInSlot.m_41774_(toRemove);
            if (stackInSlot.m_41613_() <= 0) {
               this.setStackInSlot(slot, ItemStack.f_41583_);
            }

            return removedStack;
         }
      } else {
         return ItemStack.f_41583_;
      }
   }

   @NotNull
   public ItemStack m_8016_(int slot) {
      if (slot >= 0 && slot < this.getSlots()) {
         ItemStack ret = this.m_8020_(slot);
         this.m_6836_(slot, ItemStack.f_41583_);
         return ret;
      } else {
         return ItemStack.f_41583_;
      }
   }

   public void m_6836_(int slot, @NotNull ItemStack stack) {
      if (slot >= 0 && slot < this.getSlots()) {
         this.setStackInSlot(slot, stack);
      }
   }

   public void m_6211_() {
      for (int i = 0; i < this.getSlots(); i++) {
         this.setStackInSlot(i, ItemStack.f_41583_);
      }
   }

   public boolean m_7013_(int slot, @NotNull ItemStack stack) {
      return this.isItemValid(slot, stack);
   }
}
