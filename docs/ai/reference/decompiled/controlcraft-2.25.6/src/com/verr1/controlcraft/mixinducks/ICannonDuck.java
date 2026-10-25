package com.verr1.controlcraft.mixinducks;

import net.minecraft.core.BlockPos;

public interface ICannonDuck {
   void controlCraft$setYaw(float var1);

   float controlCraft$getYaw();

   void controlCraft$setPitch(float var1);

   float controlCraft$getPitch();

   void controlCraft$fire(int var1, boolean var2);

   void controlCraft$assemble();

   void controlCraft$disassemble();

   BlockPos controlCraft$getBlockPos();
}
