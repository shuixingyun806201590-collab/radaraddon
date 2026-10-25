package com.verr1.taov.items.battery;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.Item.Properties;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.capabilities.ICapabilityProvider;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.energy.IEnergyStorage;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public class BatteryItem extends Item {
   public static final int CAPACITY = 10000;
   public static final int MAX_TRANSFER = 100;
   public static final int DURABILITY_STEPS = 1000;
   private static final int BAR_COLOR = 6673534;

   public BatteryItem(Properties properties) {
      super(properties);
   }

   @NotNull
   public Component m_7626_(@NotNull ItemStack stack) {
      return Component.m_237113_("Battery");
   }

   public boolean m_142522_(@NotNull ItemStack stack) {
      return true;
   }

   public int m_142158_(@NotNull ItemStack stack) {
      return Math.round(13.0F * (float)getStoredEnergy(stack) / 10000.0F);
   }

   public int m_142159_(@NotNull ItemStack stack) {
      return 6673534;
   }

   public void m_7373_(@NotNull ItemStack stack, @Nullable Level level, @NotNull List<Component> tooltip, @NotNull TooltipFlag isAdvanced) {
      tooltip.add(Component.m_237113_(getStoredEnergy(stack) + " / 10000 FE").m_130940_(ChatFormatting.GRAY));
   }

   @Nullable
   public ICapabilityProvider initCapabilities(@NotNull ItemStack stack, @Nullable CompoundTag nbt) {
      return new BatteryItem.BatteryCapabilityProvider(stack);
   }

   public static int getStoredEnergy(ItemStack stack) {
      if (stack.m_41619_()) {
         return 0;
      } else {
         int maxDamage = Math.max(1, stack.m_41776_());
         int clampedDamage = Mth.m_14045_(stack.m_41773_(), 0, maxDamage);
         int remainingDurability = maxDamage - clampedDamage;
         return Mth.m_14045_(Math.round((float)remainingDurability * (10000.0F / (float)maxDamage)), 0, 10000);
      }
   }

   private static void setStoredEnergy(ItemStack stack, int energy) {
      int clampedEnergy = Mth.m_14045_(energy, 0, 10000);
      int maxDamage = Math.max(1, stack.m_41776_());
      int damage = maxDamage - Math.round((float)clampedEnergy * ((float)maxDamage / 10000.0F));
      stack.m_41721_(Mth.m_14045_(damage, 0, maxDamage));
   }

   private static class BatteryCapabilityProvider implements ICapabilityProvider {
      private final LazyOptional<IEnergyStorage> energy;

      private BatteryCapabilityProvider(ItemStack stack) {
         this.energy = LazyOptional.of(() -> new BatteryItem.BatteryEnergyStorage(stack));
      }

      @NotNull
      public <T> LazyOptional<T> getCapability(@NotNull Capability<T> cap, @Nullable Direction side) {
         return cap == ForgeCapabilities.ENERGY ? this.energy.cast() : LazyOptional.empty();
      }
   }

   private static class BatteryEnergyStorage implements IEnergyStorage {
      private final ItemStack stack;

      private BatteryEnergyStorage(ItemStack stack) {
         this.stack = stack;
      }

      public int receiveEnergy(int maxReceive, boolean simulate) {
         if (maxReceive > 0 && !this.stack.m_41619_()) {
            int stored = this.getEnergyStored();
            int received = Math.min(10000 - stored, Math.min(100, maxReceive));
            if (received <= 0) {
               return 0;
            } else {
               if (!simulate) {
                  BatteryItem.setStoredEnergy(this.stack, stored + received);
               }

               return received;
            }
         } else {
            return 0;
         }
      }

      public int extractEnergy(int maxExtract, boolean simulate) {
         if (maxExtract > 0 && !this.stack.m_41619_()) {
            int stored = this.getEnergyStored();
            int extracted = Math.min(stored, Math.min(100, maxExtract));
            if (extracted <= 0) {
               return 0;
            } else {
               if (!simulate) {
                  BatteryItem.setStoredEnergy(this.stack, stored - extracted);
               }

               return extracted;
            }
         } else {
            return 0;
         }
      }

      public int getEnergyStored() {
         return BatteryItem.getStoredEnergy(this.stack);
      }

      public int getMaxEnergyStored() {
         return 10000;
      }

      public boolean canExtract() {
         return true;
      }

      public boolean canReceive() {
         return true;
      }
   }
}
