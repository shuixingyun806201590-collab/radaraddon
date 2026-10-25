package com.verr1.taov.foundation.client.info_display;

import net.minecraft.world.item.ItemStack;

public interface InfoProvider {
   float getProgress();

   default float getSecondProgress() {
      return -1.0F;
   }

   ItemStack infoRenderedStack();
}
