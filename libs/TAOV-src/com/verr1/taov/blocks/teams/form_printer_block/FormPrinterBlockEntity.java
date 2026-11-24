package com.verr1.taov.blocks.teams.form_printer_block;

import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.item.SmartInventory;
import com.verr1.taov.index.TaovItems;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public class FormPrinterBlockEntity extends SmartBlockEntity {
   public SmartInventory inventory = new SmartInventory(1, this);

   public FormPrinterBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
   }

   public void addBehaviours(List<BlockEntityBehaviour> list) {
   }

   public boolean insertItem(ItemStack stack) {
      if (!this.inventory.getStackInSlot(0).m_41619_()) {
         return false;
      } else {
         this.inventory.insertItem(0, stack, false);
         this.changeAndUpdate();
         return true;
      }
   }

   public ItemStack extractItem() {
      ItemStack out = this.inventory.extractItem(0, 1, false);
      this.changeAndUpdate();
      return out;
   }

   public void clearInventory() {
      this.inventory.m_6211_();
      this.m_6596_();
   }

   public void printForm() {
      this.inventory.setStackInSlot(0, new ItemStack(TaovItems.TEAM_REQUEST_FORM, 1));
      this.changeAndUpdate();
   }

   public void changeAndUpdate() {
      this.m_6596_();
      if (this.f_58857_ instanceof ServerLevel sl) {
         sl.m_7260_(this.f_58858_, this.m_58900_(), this.m_58900_(), 3);
      }
   }

   protected void write(CompoundTag tag, boolean clientPacket) {
      tag.m_128365_("Inventory", this.inventory.serializeNBT());
      super.write(tag, clientPacket);
   }

   protected void read(CompoundTag tag, boolean clientPacket) {
      this.inventory.deserializeNBT(tag.m_128469_("Inventory"));
      super.read(tag, clientPacket);
   }
}
