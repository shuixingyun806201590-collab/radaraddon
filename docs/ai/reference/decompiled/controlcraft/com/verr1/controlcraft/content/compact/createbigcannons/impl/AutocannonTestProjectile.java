/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.world.entity.EntityType
 *  net.minecraft.world.level.Level
 *  rbasamoyai.createbigcannons.munitions.autocannon.flak.FlakAutocannonProjectile
 */
package com.verr1.controlcraft.content.compact.createbigcannons.impl;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import rbasamoyai.createbigcannons.munitions.autocannon.flak.FlakAutocannonProjectile;

public class AutocannonTestProjectile
extends FlakAutocannonProjectile {
    private boolean drag = false;

    public AutocannonTestProjectile(EntityType<? extends FlakAutocannonProjectile> type, Level level) {
        super(type, level);
    }

    public boolean drag() {
        return this.drag;
    }

    public void setDrag(boolean drag) {
        this.drag = drag;
    }

    protected double getDragForce() {
        return this.drag ? super.getDragForce() : 0.0;
    }
}

