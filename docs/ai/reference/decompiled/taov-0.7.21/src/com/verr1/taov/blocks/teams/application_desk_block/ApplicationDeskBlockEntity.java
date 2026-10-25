package com.verr1.taov.blocks.teams.application_desk_block;

import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.item.SmartInventory;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

public class ApplicationDeskBlockEntity extends SmartBlockEntity {
   public SmartInventory inventory = new SmartInventory(1, this);

   public ApplicationDeskBlockEntity(BlockEntityType<?> typeIn, BlockPos pos, BlockState state) {
      super(typeIn, pos, state);
   }

   public void addBehaviours(List<BlockEntityBehaviour> list) {
   }

   public boolean insertItem(ItemStack stack) {
      if (!this.inventory.getStackInSlot(0).m_41619_()) {
         return false;
      } else {
         this.inventory.insertItem(0, stack, false);
         this.m_6596_();
         if (this.f_58857_ instanceof ServerLevel sl) {
            sl.m_7260_(this.f_58858_, this.m_58900_(), this.m_58900_(), 3);
         }

         return true;
      }
   }

   public ItemStack extractItem() {
      ItemStack out = this.inventory.extractItem(0, 1, false);
      this.m_6596_();
      if (this.f_58857_ instanceof ServerLevel sl) {
         sl.m_7260_(this.f_58858_, this.m_58900_(), this.m_58900_(), 3);
      }

      return out;
   }

   public void clearInventory() {
      this.inventory.m_6211_();
      this.m_6596_();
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
