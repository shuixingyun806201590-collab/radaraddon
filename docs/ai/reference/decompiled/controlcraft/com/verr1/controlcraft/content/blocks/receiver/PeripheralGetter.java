/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  dan200.computercraft.api.peripheral.IPeripheral
 *  dan200.computercraft.impl.Peripherals
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Direction
 *  net.minecraft.server.level.ServerLevel
 *  org.jetbrains.annotations.Nullable
 */
package com.verr1.controlcraft.content.blocks.receiver;

import com.verr1.controlcraft.content.compact.createbigcannons.CreateBigCannonsCompact;
import dan200.computercraft.api.peripheral.IPeripheral;
import dan200.computercraft.impl.Peripherals;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;

public class PeripheralGetter {
    @Nullable
    public static IPeripheral get(ServerLevel level, BlockPos pos, Direction dir) {
        IPeripheral general = Peripherals.getPeripheral((ServerLevel)level, (BlockPos)pos, (Direction)dir, () -> {});
        IPeripheral compact = CreateBigCannonsCompact.cannonMountPeripheral(level, pos);
        if (compact == null) {
            return general;
        }
        return compact;
    }
}

