package com.verr1.taov.blocks;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.items.IItemHandler;

public interface IInventoryHolder {
   ServerLevel level();

   BlockPos m_58899_();

   IItemHandler inventory();

   default void dropInventory() {
      for (int i = 0; i < this.inventory().getSlots(); i++) {
         ItemStack stack = this.inventory().extractItem(i, 64, false);
         if (!stack.m_41619_()) {
            ItemEntity ie = new ItemEntity(EntityType.f_20461_, this.level());
            ie.m_32045_(stack);
            ie.m_146884_(Vec3.m_82512_(this.m_58899_()));
            this.level().m_7967_(ie);
         }
      }
   }
}
