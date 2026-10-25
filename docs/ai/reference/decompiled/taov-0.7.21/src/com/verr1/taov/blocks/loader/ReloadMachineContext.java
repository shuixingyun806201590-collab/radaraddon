package com.verr1.taov.blocks.loader;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

public interface ReloadMachineContext {
   @Nullable
   ReloadDest resolveDestination(BlockPos var1);

   @Nullable
   ReloadSrc resolveSource(BlockPos var1);

   ReloadTransferContext createTransferContext(ItemStack var1);

   default int onTransfer(@Nullable ReloadSrc source, BlockPos sourcePos, @Nullable ReloadDest destination, BlockPos destinationPos, ItemStack transferredStack) {
      return 0;
   }
}
