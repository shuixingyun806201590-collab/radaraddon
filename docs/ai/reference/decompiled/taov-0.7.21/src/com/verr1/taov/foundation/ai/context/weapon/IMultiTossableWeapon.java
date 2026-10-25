package com.verr1.taov.foundation.ai.context.weapon;

import org.jetbrains.annotations.NotNull;

public interface IMultiTossableWeapon extends IAIWeapon {
   @NotNull
   @Override
   Object property();

   int remain();

   int cooldown();

   void tick();
}
