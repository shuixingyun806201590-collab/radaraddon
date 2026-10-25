package com.verr1.controlcraft.foundation.api.operatable;

public interface Executable extends Runnable {
   boolean shouldRun();

   boolean shouldRemove();

   default void onRemove() {
   }

   void tick();
}
