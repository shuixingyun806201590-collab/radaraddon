package com.verr1.taov.blocks.loader;

import net.minecraft.world.item.ItemStack;

public record ReloadTransferContext(ItemStack transferredStack, ReloadLoaderBlockEntity reloader) {
   public ReloadTransferContext(ItemStack transferredStack, ReloadLoaderBlockEntity reloader) {
      transferredStack = transferredStack == null ? ItemStack.f_41583_ : transferredStack.m_41777_();
      this.transferredStack = transferredStack;
      this.reloader = reloader;
   }
}
