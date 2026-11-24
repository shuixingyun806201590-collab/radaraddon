package com.verr1.taov.foundation.ui.menu.schematic;

import com.simibubi.create.foundation.gui.menu.MenuBase;
import com.verr1.taov.blocks.schematic_anchor.SchematicAnchorInventory;
import com.verr1.taov.index.TaovItems;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.SlotItemHandler;
import org.jetbrains.annotations.NotNull;

public class SchematicAnchorMenu extends MenuBase<SchematicAnchorInventory> {
   public Slot schematicSlot;
   public BlockPos position;

   public SchematicAnchorMenu(MenuType<?> type, int id, Inventory inv, FriendlyByteBuf extraData) {
      super(type, id, inv, extraData);
   }

   public SchematicAnchorMenu(MenuType<?> type, int id, Inventory inv, SchematicAnchorInventory content) {
      super(type, id, inv, content);
   }

   protected SchematicAnchorInventory createOnClient(FriendlyByteBuf extraData) {
      this.position = extraData.m_130135_();
      return new SchematicAnchorInventory(null);
   }

   protected void initAndReadInventory(SchematicAnchorInventory contentHolder) {
   }

   public void m_38946_() {
      super.m_38946_();
   }

   protected void addSlots() {
      this.schematicSlot = new SlotItemHandler((IItemHandler)this.contentHolder, 0, 80, 5) {
         public boolean m_5857_(@NotNull ItemStack stack) {
            return stack.m_150930_((Item)TaovItems.SCHEMATIC_ITEM.get());
         }

         public void m_5852_(@NotNull ItemStack stack) {
            super.m_5852_(stack);
            ((SchematicAnchorInventory)SchematicAnchorMenu.this.contentHolder).m_6596_();
         }
      };
      this.m_38897_(this.schematicSlot);
      this.addPlayerSlots(26, 82);
   }

   protected void saveData(SchematicAnchorInventory contentHolder) {
      contentHolder.m_6596_();
   }

   @NotNull
   public ItemStack m_7648_(@NotNull Player playerIn, int index) {
      Slot clickedSlot = this.m_38853_(index);
      if (!clickedSlot.m_6657_()) {
         return ItemStack.f_41583_;
      } else {
         ItemStack stack = clickedSlot.m_7993_();
         this.m_38903_(stack, 0, this.f_38839_.size(), false);
         return ItemStack.f_41583_;
      }
   }
}
