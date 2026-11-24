package com.verr1.taov.blocks.rocket_rack;

import net.minecraft.core.Direction;

public interface IRedstoneListener {
   void onRedstoneUpdate(int var1);

   default void onRedstoneUpdate(int i, Direction direction) {
      this.onRedstoneUpdate(i);
   }
}
