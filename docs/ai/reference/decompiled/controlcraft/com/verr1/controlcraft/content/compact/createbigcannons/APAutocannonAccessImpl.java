/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.world.entity.Entity
 *  net.minecraft.world.entity.projectile.Projectile
 *  net.minecraft.world.phys.Vec3
 *  rbasamoyai.createbigcannons.munitions.autocannon.AbstractAutocannonProjectile
 */
package com.verr1.controlcraft.content.compact.createbigcannons;

import com.verr1.controlcraft.content.compact.createbigcannons.APAutocannonAccess;
import java.util.Optional;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import rbasamoyai.createbigcannons.munitions.autocannon.AbstractAutocannonProjectile;

public class APAutocannonAccessImpl
implements APAutocannonAccess {
    private final AbstractAutocannonProjectile ap;

    public APAutocannonAccessImpl(AbstractAutocannonProjectile ap) {
        this.ap = ap;
    }

    @Override
    public void setPos(Vec3 pos) {
        this.ap.m_146884_(pos);
    }

    @Override
    public void setTracer(boolean tracer) {
        this.ap.setTracer(tracer);
    }

    @Override
    public void setLifetime(int life) {
        this.ap.setLifetime(life);
    }

    @Override
    public void shoot(double x, double y, double z, double vel, double spread) {
        this.ap.m_6686_(x, y, z, (float)vel, (float)spread);
    }

    @Override
    public void addToLevel() {
        Optional.of(this.ap.m_9236_()).ifPresent(level -> level.m_7967_((Entity)this.ap));
    }

    @Override
    public Projectile getProjectile() {
        return this.ap;
    }
}

