package com.verr1.taov.foundation.ui.menu.reloader;

import com.simibubi.create.foundation.gui.menu.MenuBase;
import com.verr1.taov.blocks.loader.ReloadLoaderInventory;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.energy.IEnergyStorage;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.SlotItemHandler;
import org.jetbrains.annotations.NotNull;

public class ReloadLoaderMenu extends MenuBase<ReloadLoaderInventory> {
   public static final int ENERGY_SLOT_INDEX = 0;
   public static final int ENERGY_SLOT_X = 16;
   public static final int ENERGY_SLOT_Y = 60;
   public static final int PLAYER_INV_X = 12;
   public static final int PLAYER_INV_Y = 116;
   public static final int PLAYER_INV_BG_X = 1;
   public static final int PLAYER_INV_BG_Y = 98;
   public Slot energySlot;
   public BlockPos position;

   public ReloadLoaderMenu(MenuType<?> type, int id, Inventory inv, FriendlyByteBuf extraData) {
      super(type, id, inv, extraData);
   }

   public ReloadLoaderMenu(MenuType<?> type, int id, Inventory inv, ReloadLoaderInventory content) {
      super(type, id, inv, content);
   }

   protected ReloadLoaderInventory createOnClient(FriendlyByteBuf extraData) {
      this.position = extraData.m_130135_();
      return new ReloadLoaderInventory(null);
   }

   protected void initAndReadInventory(ReloadLoaderInventory contentHolder) {
   }

   protected void addSlots() {
      this.energySlot = new SlotItemHandler((IItemHandler)this.contentHolder, 0, 16, 60) {
         public boolean m_5857_(@NotNull ItemStack stack) {
            return stack.getCapability(ForgeCapabilities.ENERGY).map(IEnergyStorage::canExtract).orElse(false);
         }

         public void m_5852_(@NotNull ItemStack stack) {
            super.m_5852_(stack);
            ((ReloadLoaderInventory)ReloadLoaderMenu.this.contentHolder).m_6596_();
         }
      };
      this.m_38897_(this.energySlot);
      this.addPlayerSlots(9, 116);
   }

   protected void saveData(ReloadLoaderInventory contentHolder) {
      contentHolder.m_6596_();
   }

   @NotNull
   public ItemStack m_7648_(@NotNull Player player, int index) {
      Slot clickedSlot = (Slot)this.f_38839_.get(index);
      if (!clickedSlot.m_6657_()) {
         return ItemStack.f_41583_;
      } else {
         ItemStack stack = clickedSlot.m_7993_();
         ItemStack original = stack.m_41777_();
         if (index == 0) {
            if (!this.m_38903_(stack, 1, this.f_38839_.size(), true)) {
               return ItemStack.f_41583_;
            }
         } else if (!this.m_38903_(stack, 0, 1, false)) {
            return ItemStack.f_41583_;
         }

         if (stack.m_41619_()) {
            clickedSlot.m_5852_(ItemStack.f_41583_);
         } else {
            clickedSlot.m_6654_();
         }

         return original;
      }
   }
}
