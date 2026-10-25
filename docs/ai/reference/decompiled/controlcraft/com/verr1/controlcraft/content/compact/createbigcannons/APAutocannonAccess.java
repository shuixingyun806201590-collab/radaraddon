/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.world.entity.projectile.Projectile
 *  net.minecraft.world.phys.Vec3
 */
package com.verr1.controlcraft.content.compact.createbigcannons;

import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;

public interface APAutocannonAccess {
    public void setPos(Vec3 var1);

    public void setTracer(boolean var1);

    public void setLifetime(int var1);

    public void shoot(double var1, double var3, double var5, double var7, double var9);

    public void addToLevel();

    public Projectile getProjectile();
}

