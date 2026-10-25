package com.verr1.controlcraft.foundation.api.operatable;

public interface IFlippableJoint {
   default void flip() {
      this.setFlipped(!this.isFlipped());
   }

   boolean isFlipped();

   void setFlipped(boolean var1);
}
