package com.verr1.taov.foundation.ai.context.air;

import org.joml.Vector3dc;

public interface IWeaponControlContext {
   void fireAt(Vector3dc var1);

   default void fire() {
      this.fireAt(this.headingInShip());
   }

   Vector3dc centerInShip();

   Vector3dc headingInShip();
}
