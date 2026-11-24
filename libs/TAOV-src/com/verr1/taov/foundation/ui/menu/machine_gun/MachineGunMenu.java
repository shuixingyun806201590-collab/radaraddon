package com.verr1.taov.foundation.ui.menu.machine_gun;

import com.simibubi.create.foundation.gui.menu.MenuBase;
import com.verr1.taov.blocks.gun.machine.MachineGunInventory;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.SlotItemHandler;
import org.jetbrains.annotations.NotNull;

public class MachineGunMenu extends MenuBase<MachineGunInventory> {
   public static final int SLOT_COUNT = 4;
   public static final int SLOT_START_X = 44;
   public static final int SLOT_Y = 44;
   public static final int SLOT_SPACING = 18;
   public static final int PLAYER_INV_X = 8;
   public static final int PLAYER_INV_Y = 104;
   public BlockPos position;
   public String initialDeviceName = "";

   public MachineGunMenu(MenuType<?> type, int id, Inventory inv, FriendlyByteBuf extraData) {
      super(type, id, inv, extraData);
   }

   public MachineGunMenu(MenuType<?> type, int id, Inventory inv, MachineGunInventory content) {
      super(type, id, inv, content);
   }

   protected MachineGunInventory createOnClient(FriendlyByteBuf extraData) {
      this.position = extraData.m_130135_();
      this.initialDeviceName = extraData.m_130136_(64);
      return new MachineGunInventory(null);
   }

   protected void initAndReadInventory(MachineGunInventory contentHolder) {
   }

   protected void addSlots() {
      for (int i = 0; i < 4; i++) {
         int x = 44 + i * 18;
         this.m_38897_(new SlotItemHandler((IItemHandler)this.contentHolder, i, x, 44) {
            public boolean m_5857_(@NotNull ItemStack stack) {
               return MachineGunInventory.isAmmo(stack.m_41720_());
            }

            public void m_5852_(@NotNull ItemStack stack) {
               super.m_5852_(stack);
            }
         });
      }

      this.addPlayerSlots(8, 106);
   }

   protected void saveData(MachineGunInventory contentHolder) {
   }

   @NotNull
   public ItemStack m_7648_(@NotNull Player player, int index) {
      Slot clickedSlot = (Slot)this.f_38839_.get(index);
      if (!clickedSlot.m_6657_()) {
         return ItemStack.f_41583_;
      } else {
         ItemStack stack = clickedSlot.m_7993_();
         ItemStack original = stack.m_41777_();
         if (index < 4) {
            if (!this.m_38903_(stack, 4, this.f_38839_.size(), true)) {
               return ItemStack.f_41583_;
            }
         } else {
            if (!MachineGunInventory.isAmmo(stack.m_41720_())) {
               return ItemStack.f_41583_;
            }

            if (!this.m_38903_(stack, 0, 4, false)) {
               return ItemStack.f_41583_;
            }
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
