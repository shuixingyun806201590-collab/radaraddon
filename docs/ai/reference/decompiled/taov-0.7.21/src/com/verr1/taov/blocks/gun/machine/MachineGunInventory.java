package com.verr1.taov.blocks.gun.machine;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.items.ItemStackHandler;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.munitions.autocannon.AbstractAutocannonProjectile;
import rbasamoyai.createbigcannons.munitions.autocannon.AutocannonAmmoItem;
import rbasamoyai.createbigcannons.munitions.autocannon.AutocannonRoundItem;
import rbasamoyai.createbigcannons.munitions.autocannon.flak.FlakAutocannonProjectile;

public class MachineGunInventory extends ItemStackHandler {
   @Nullable
   private final MachineGunBlockEntity delegate;

   public MachineGunInventory(@Nullable MachineGunBlockEntity delegate) {
      super(4);
      this.delegate = delegate;
   }

   protected void onContentsChanged(int slot) {
      if (this.delegate != null) {
         this.delegate.m_6596_();
      }
   }

   public boolean isItemValid(int slot, ItemStack stack) {
      return isAmmo(stack.m_41720_());
   }

   @Nullable
   public AbstractAutocannonProjectile poll(Level level) {
      int slot = this.firstNonEmptySlot();
      if (slot < 0) {
         return null;
      } else {
         ItemStack ammo = this.extractItem(slot, 1, false);
         if (ammo.m_41619_()) {
            return null;
         } else {
            AbstractAutocannonProjectile projectile = createProjectile(ammo, level);
            if (projectile == null) {
               return null;
            } else {
               CompoundTag projectileTag = ammo.m_41784_().m_128469_("Projectile").m_128469_("tag");
               boolean tracer = projectileTag.m_128441_("Tracer") && projectileTag.m_128471_("Tracer");
               projectile.setTracer(tracer);
               if (projectile instanceof FlakAutocannonProjectile flakProjectile) {
                  flakProjectile.setFuze(ItemStack.m_41712_(projectileTag.m_128469_("Fuze")));
               }

               return projectile;
            }
         }
      }
   }

   public static boolean isAmmo(Item item) {
      return item instanceof AutocannonRoundItem || item instanceof AutocannonAmmoItem;
   }

   private int firstNonEmptySlot() {
      for (int i = 0; i < this.getSlots(); i++) {
         ItemStack stack = this.getStackInSlot(i);
         if (!stack.m_41619_() && isAmmo(stack.m_41720_())) {
            return i;
         }
      }

      return -1;
   }

   @Nullable
   private static AbstractAutocannonProjectile createProjectile(ItemStack ammo, Level level) {
      if (ammo.m_41720_() instanceof AutocannonRoundItem roundItem) {
         return roundItem.getAutocannonProjectile(ammo, level);
      } else {
         return ammo.m_41720_() instanceof AutocannonAmmoItem ammoItem ? ammoItem.getAutocannonProjectile(ammo, level) : null;
      }
   }
}
