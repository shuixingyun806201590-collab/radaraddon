package com.verr1.taov.blocks.gun.ammo;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Container;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.ItemStackHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.munitions.autocannon.AbstractAutocannonProjectile;
import rbasamoyai.createbigcannons.munitions.autocannon.AutocannonAmmoItem;
import rbasamoyai.createbigcannons.munitions.autocannon.AutocannonRoundItem;
import rbasamoyai.createbigcannons.munitions.autocannon.flak.FlakAutocannonProjectile;

public class GunAmmoInventory extends ItemStackHandler implements MenuProvider, Container {
   private final GunAmmoBlockEntity delegate;

   public GunAmmoInventory(GunAmmoBlockEntity delegate) {
      super(9);
      this.delegate = delegate;
   }

   @NotNull
   public Component m_5446_() {
      return Component.m_237113_("Gun Ammo");
   }

   @Nullable
   public AbstractContainerMenu m_7208_(int id, @NotNull Inventory inv, @NotNull Player player) {
      return new ChestMenu(MenuType.f_39957_, id, inv, this, 1);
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

   public void m_6596_() {
      this.delegate.m_6596_();
   }

   protected int firstNonEmpty() {
      for (int i = 0; i < this.getSlots(); i++) {
         ItemStack stack = this.getStackInSlot(i);
         if (!stack.m_41619_() && isAmmo(stack.m_41720_())) {
            return i;
         }
      }

      return -1;
   }

   public AbstractAutocannonProjectile poll() {
      int slot = this.firstNonEmpty();
      if (slot == -1) {
         return null;
      } else {
         ItemStack ammo = this.extractItem(slot, 1, false);
         if (ammo.m_41619_()) {
            return null;
         } else {
            AbstractAutocannonProjectile proj = null;
            if (ammo.m_41720_() instanceof AutocannonRoundItem roundItem) {
               proj = roundItem.getAutocannonProjectile(ammo, this.delegate.level());
            }

            if (ammo.m_41720_() instanceof AutocannonAmmoItem ammoItem) {
               proj = ammoItem.getAutocannonProjectile(ammo, this.delegate.level());
            }

            if (proj == null) {
               return null;
            } else {
               CompoundTag fuze_tracer = ammo.m_41784_().m_128469_("Projectile").m_128469_("tag");
               boolean tracer = fuze_tracer.m_128441_("Tracer") && fuze_tracer.m_128471_("Tracer");
               proj.setTracer(tracer);
               if (proj instanceof FlakAutocannonProjectile flak) {
                  ItemStack fuze = ItemStack.m_41712_(fuze_tracer.m_128469_("Fuze"));
                  flak.setFuze(fuze);
               }

               return proj;
            }
         }
      }
   }

   public boolean m_6542_(@NotNull Player player) {
      return !this.delegate.m_58901_();
   }

   public void m_6211_() {
      for (int i = 0; i < this.getSlots(); i++) {
         this.setStackInSlot(i, ItemStack.f_41583_);
      }
   }

   public boolean isItemValid(int slot, @NotNull ItemStack stack) {
      return isAmmo(stack.m_41720_());
   }

   public static boolean isAmmo(Item item) {
      return item instanceof AutocannonRoundItem || item instanceof AutocannonAmmoItem;
   }

   public boolean m_7013_(int slot, @NotNull ItemStack stack) {
      return this.isItemValid(slot, stack);
   }
}
