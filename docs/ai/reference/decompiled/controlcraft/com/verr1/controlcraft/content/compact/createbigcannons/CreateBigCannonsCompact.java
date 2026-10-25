/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  dan200.computercraft.api.peripheral.IPeripheral
 *  net.minecraft.core.BlockPos
 *  net.minecraft.server.level.ServerLevel
 *  net.minecraft.world.entity.projectile.Projectile
 *  net.minecraft.world.level.Level
 *  net.minecraft.world.level.Level$ExplosionInteraction
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraftforge.fml.ModList
 *  org.jetbrains.annotations.Nullable
 */
package com.verr1.controlcraft.content.compact.createbigcannons;

import com.verr1.controlcraft.content.compact.createbigcannons.APAutocannonAccess;
import com.verr1.controlcraft.content.compact.createbigcannons.ICBCCompactAccess;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import dan200.computercraft.api.peripheral.IPeripheral;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.fml.ModList;
import org.jetbrains.annotations.Nullable;

public class CreateBigCannonsCompact {
    static ICBCCompactAccess getter;

    @Nullable
    public static IPeripheral cannonMountPeripheral(ServerLevel level, BlockPos pos) {
        if (getter == null) {
            return null;
        }
        return getter.getComputercraft(level, pos);
    }

    @Nullable
    public static NamedComponent cannonMountPlant(ServerLevel level, BlockPos pos) {
        if (getter == null) {
            return null;
        }
        return getter.getCimulink(level, pos);
    }

    @Nullable
    public static BlockState cannonMountBlock(int type) {
        if (getter == null) {
            return null;
        }
        return getter.cannonMountBlock(type);
    }

    @Nullable
    public static APAutocannonAccess createAutocannonAp(Level level) {
        if (getter == null) {
            return null;
        }
        return getter.createAutocannonAp(level);
    }

    @Nullable
    public static Projectile createHEShell(Level level) {
        if (getter == null) {
            return null;
        }
        return getter.createHEShell(level);
    }

    public static void createExplosion(Level level, double x, double y, double z, double radius, boolean fire, Level.ExplosionInteraction interaction) {
        if (getter == null) {
            return;
        }
        getter.createExplosion(level, x, y, z, radius, fire, interaction);
    }

    public static void init() {
        if (!ModList.get().isLoaded("createbigcannons")) {
            return;
        }
        try {
            Class<?> clazz = Class.forName("com.verr1.controlcraft.content.compact.createbigcannons.impl.CBCCompactAccessImpl");
            getter = (ICBCCompactAccess)clazz.getDeclaredConstructor(new Class[0]).newInstance(new Object[0]);
        }
        catch (Exception e) {
            throw new RuntimeException("Failed to initialize CreateBigCannonsCompact", e);
        }
    }
}

