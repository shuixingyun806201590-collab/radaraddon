package com.verr1.controlcraft.content.compact.createbigcannons;

import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;

public interface APAutocannonAccess {
   void setPos(Vec3 var1);

   void setTracer(boolean var1);

   void setLifetime(int var1);

   void shoot(double var1, double var3, double var5, double var7, double var9);

   void addToLevel();

   Projectile getProjectile();
}
