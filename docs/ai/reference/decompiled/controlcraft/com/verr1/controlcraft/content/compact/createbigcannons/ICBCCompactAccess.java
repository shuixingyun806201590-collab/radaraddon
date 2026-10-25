/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  dan200.computercraft.api.peripheral.IPeripheral
 *  net.minecraft.core.BlockPos
 *  net.minecraft.server.level.ServerLevel
 *  net.minecraft.world.entity.projectile.Projectile
 *  net.minecraft.world.level.Explosion
 *  net.minecraft.world.level.Level
 *  net.minecraft.world.level.Level$ExplosionInteraction
 *  net.minecraft.world.level.block.state.BlockState
 */
package com.verr1.controlcraft.content.compact.createbigcannons;

import com.verr1.controlcraft.content.compact.createbigcannons.APAutocannonAccess;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import dan200.computercraft.api.peripheral.IPeripheral;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

public interface ICBCCompactAccess {
    public IPeripheral getComputercraft(ServerLevel var1, BlockPos var2);

    public NamedComponent getCimulink(ServerLevel var1, BlockPos var2);

    public BlockState cannonMountBlock(int var1);

    public APAutocannonAccess createAutocannonAp(Level var1);

    public Projectile createHEShell(Level var1);

    public Explosion createExplosion(Level var1, double var2, double var4, double var6, double var8, boolean var10, Level.ExplosionInteraction var11);
}

