package com.verr1.taov.items.forbes_aa;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import rbasamoyai.createbigcannons.index.CBCItems;
import rbasamoyai.createbigcannons.munitions.autocannon.AutocannonAmmoItem;
import rbasamoyai.createbigcannons.munitions.autocannon.AutocannonCartridgeItem;

public class ForbesMagazineItem extends Item {
   public static final int DEFAULT_CAPACITY = 20;
   private static final String TAG_AMMO = "Ammo";
   private static final String TAG_CAPACITY = "Capacity";

   public ForbesMagazineItem(Properties properties) {
      super(properties);
   }

   public ItemStack m_7968_() {
      return createFilledMagazine(new ItemStack(this), defaultAmmo(20), 20);
   }

   public void m_7373_(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
      super.m_7373_(stack, level, tooltip, flag);
      ItemStack ammo = getAmmoStack(stack);
      int count = ammo.m_41613_();
      int capacity = getCapacity(stack);
      tooltip.add(Component.m_237113_("Rounds: " + count + "/" + capacity).m_130940_(ChatFormatting.GRAY));
      if (!ammo.m_41619_()) {
         tooltip.add(Component.m_237113_("Ammo: ").m_7220_(ammo.m_41786_()).m_130940_(ChatFormatting.DARK_GRAY));
      }
   }

   public static boolean isMagazine(ItemStack stack) {
      return stack.m_41720_() instanceof ForbesMagazineItem;
   }

   public static boolean isValidMagazine(ItemStack stack) {
      if (!isMagazine(stack)) {
         return false;
      } else {
         ItemStack ammo = getAmmoStack(stack);
         return !ammo.m_41619_() && ammo.m_41720_() instanceof AutocannonAmmoItem;
      }
   }

   public static int getCapacity(ItemStack stack) {
      CompoundTag tag = stack.m_41783_();
      return tag != null && tag.m_128425_("Capacity", 3) ? Math.max(1, tag.m_128451_("Capacity")) : 20;
   }

   public static int getAmmoCount(ItemStack stack) {
      return getAmmoStack(stack).m_41613_();
   }

   public static ItemStack getAmmoStack(ItemStack stack) {
      CompoundTag tag = stack.m_41783_();
      return tag != null && tag.m_128425_("Ammo", 10) ? ItemStack.m_41712_(tag.m_128469_("Ammo")) : ItemStack.f_41583_;
   }

   public static ItemStack pollAmmo(ItemStack magazine) {
      if (!isValidMagazine(magazine)) {
         return ItemStack.f_41583_;
      } else {
         ItemStack ammo = getAmmoStack(magazine);
         ItemStack shot = ammo.m_41620_(1);
         writeAmmo(magazine, ammo);
         return shot;
      }
   }

   public static ItemStack createFilledMagazine(ItemStack magazine, ItemStack ammo, int capacity) {
      if (!isMagazine(magazine)) {
         return ItemStack.f_41583_;
      } else {
         ItemStack storedAmmo = ammo.m_41777_();
         storedAmmo.m_41764_(Math.min(Math.max(0, storedAmmo.m_41613_()), Math.max(1, capacity)));
         CompoundTag tag = magazine.m_41784_();
         tag.m_128405_("Capacity", Math.max(1, capacity));
         writeAmmo(magazine, storedAmmo);
         return magazine;
      }
   }

   private static void writeAmmo(ItemStack magazine, ItemStack ammo) {
      CompoundTag tag = magazine.m_41784_();
      if (ammo.m_41619_()) {
         tag.m_128473_("Ammo");
      } else {
         tag.m_128365_("Ammo", ammo.m_41739_(new CompoundTag()));
      }
   }

   private static ItemStack defaultAmmo(int count) {
      ItemStack cartridge = CBCItems.AUTOCANNON_CARTRIDGE.asStack(count);
      AutocannonCartridgeItem.writeProjectile(CBCItems.AP_AUTOCANNON_ROUND.asStack(), cartridge);
      return cartridge;
   }
}
