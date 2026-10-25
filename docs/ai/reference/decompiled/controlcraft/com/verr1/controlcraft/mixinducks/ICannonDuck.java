/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.core.BlockPos
 */
package com.verr1.controlcraft.mixinducks;

import net.minecraft.core.BlockPos;

public interface ICannonDuck {
    public void controlCraft$setYaw(float var1);

    public float controlCraft$getYaw();

    public void controlCraft$setPitch(float var1);

    public float controlCraft$getPitch();

    public void controlCraft$fire(int var1, boolean var2);

    public void controlCraft$assemble();

    public void controlCraft$disassemble();

    public BlockPos controlCraft$getBlockPos();
}

