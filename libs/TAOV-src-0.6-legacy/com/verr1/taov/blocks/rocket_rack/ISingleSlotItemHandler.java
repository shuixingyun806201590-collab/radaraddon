package com.verr1.taov.blocks.rocket_rack;

import net.minecraft.world.item.ItemStack;

public interface ISingleSlotItemHandler {
   ItemStack insertItem(ItemStack var1, boolean var2);

   ItemStack extractItem(int var1, boolean var2);
}
