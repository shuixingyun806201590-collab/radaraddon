/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.world.entity.Entity
 *  net.minecraft.world.level.BlockGetter
 *  org.jetbrains.annotations.NotNull
 *  org.jetbrains.annotations.Nullable
 *  org.joml.Vector3dc
 *  org.spongepowered.asm.mixin.Unique
 *  org.valkyrienskies.core.api.ships.ClientShip
 */
package com.verr1.controlcraft.mixinducks;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3dc;
import org.spongepowered.asm.mixin.Unique;
import org.valkyrienskies.core.api.ships.ClientShip;

public interface ICameraDuck {
    public void controlCraft$setDetached(boolean var1);

    @Unique
    public void controlCraft$setupWithShipMounted(@NotNull BlockGetter var1, @NotNull Entity var2, boolean var3, boolean var4, float var5, @Nullable ClientShip var6, @NotNull Vector3dc var7, boolean var8);
}

