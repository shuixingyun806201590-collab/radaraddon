package com.verr1.controlcraft.mixinducks;

import net.minecraft.world.phys.Vec3;

public interface IEntityDuck {
   void controlCraft$setClientGlowing(int var1);

   Vec3 controlCraft$velocityObserver();

   void controlCraftOldVS$tickObserver();
}
