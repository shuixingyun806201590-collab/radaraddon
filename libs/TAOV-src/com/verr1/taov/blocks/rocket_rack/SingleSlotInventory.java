package com.verr1.taov.blocks.rocket_rack;

import com.verr1.controlcraft.utils.CompoundTagBuilder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.IItemHandler;
import org.jetbrains.annotations.NotNull;

public abstract class SingleSlotInventory implements IItemHandler {
   protected ItemStack loaded = ItemStack.f_41583_;

   public int getSlots() {
      return 1;
   }

   @NotNull
   public ItemStack getStackInSlot(int slot) {
      return this.loaded;
   }

   @NotNull
   public ItemStack insertItem(int slot, @NotNull ItemStack stack, boolean simulate) {
      if (slot > 0) {
         return stack;
      } else if (this.canInsert(stack)) {
         ItemStack s = stack.m_41777_();
         s.m_41774_(1);
         if (s.m_41613_() >= 0) {
            if (!simulate) {
               this.loaded = stack.m_41777_();
               this.loaded.m_41764_(1);
               this.onLoad(this.loaded);
            }

            return s;
         } else {
            return stack;
         }
      } else {
         return stack;
      }
   }

   protected void onLoad(ItemStack stack) {
      this.onContentChanged();
   }

   public boolean canInsert(ItemStack stack) {
      return this.loaded.m_41619_() && this.filterItem(stack);
   }

   public boolean isEmpty() {
      return this.loaded.m_41619_();
   }

   @NotNull
   public ItemStack extractItem(int slot, int amount, boolean simulate) {
      if (slot <= 0 && !this.loaded.m_41619_() && amount > 0) {
         ItemStack extracted = this.loaded.m_41777_();
         extracted.m_41764_(Math.min(amount, this.loaded.m_41613_()));
         if (!simulate) {
            this.loaded = ItemStack.f_41583_;
            this.onContentChanged();
         }

         return extracted;
      } else {
         return ItemStack.f_41583_;
      }
   }

   protected abstract void onContentChanged();

   public int getSlotLimit(int slot) {
      return 1;
   }

   public boolean isItemValid(int slot, @NotNull ItemStack stack) {
      return slot == 0;
   }

   protected abstract boolean filterItem(ItemStack var1);

   public CompoundTag serialize() {
      return CompoundTagBuilder.create().withCompound("loaded", this.loaded.serializeNBT()).build();
   }

   public void deserialize(CompoundTag tag) {
      this.loaded = ItemStack.m_41712_(tag.m_128469_("loaded"));
   }

   public ItemStack loaded() {
      return this.loaded;
   }
}
