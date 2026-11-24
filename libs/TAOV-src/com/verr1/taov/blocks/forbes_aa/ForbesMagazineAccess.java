package com.verr1.taov.blocks.forbes_aa;

import com.verr1.taov.items.forbes_aa.ForbesMagazineItem;
import net.minecraft.world.item.ItemStack;

final class ForbesMagazineAccess {
   private ForbesMagazineAccess() {
   }

   static boolean hasMagazine(ItemStack stack) {
      return ForbesMagazineItem.isValidMagazine(stack);
   }

   static ItemStack pollAmmo(ItemStack stack) {
      return ForbesMagazineItem.pollAmmo(stack);
   }
}
