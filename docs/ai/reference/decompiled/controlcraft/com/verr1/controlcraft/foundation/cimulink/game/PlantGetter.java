/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.content.kinetics.speedController.SpeedControllerBlockEntity
 *  net.minecraft.core.BlockPos
 *  net.minecraft.server.level.ServerLevel
 *  net.minecraft.world.level.Level
 *  net.minecraft.world.level.block.entity.BlockEntity
 *  org.jetbrains.annotations.Nullable
 */
package com.verr1.controlcraft.foundation.cimulink.game;

import com.simibubi.create.content.kinetics.speedController.SpeedControllerBlockEntity;
import com.verr1.controlcraft.content.compact.createbigcannons.CreateBigCannonsCompact;
import com.verr1.controlcraft.content.compact.tweak.TweakControllerCompact;
import com.verr1.controlcraft.content.compact.vssw.VSSWCompact;
import com.verr1.controlcraft.content.links.proxy.ProxyLinkBlockEntity;
import com.verr1.controlcraft.foundation.BlockEntityGetter;
import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import com.verr1.controlcraft.foundation.cimulink.game.IPlant;
import com.verr1.controlcraft.foundation.cimulink.game.peripheral.SpeedControllerPlant;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;

public class PlantGetter {
    @Nullable
    public static NamedComponent get(ServerLevel level, BlockPos pos) {
        BlockEntity be = BlockEntityGetter.getLevelBlockEntityAt((Level)level, pos, BlockEntity.class).orElse(null);
        if (be instanceof IPlant) {
            IPlant iPlant = (IPlant)be;
            if (!(be instanceof ProxyLinkBlockEntity)) {
                return iPlant.plant();
            }
        }
        if (be instanceof SpeedControllerBlockEntity) {
            SpeedControllerBlockEntity sp = (SpeedControllerBlockEntity)be;
            return new SpeedControllerPlant(sp);
        }
        NamedComponent tweak = TweakControllerCompact.tweakedControllerPlant(level, pos);
        if (tweak != null) {
            return tweak;
        }
        NamedComponent cannon = CreateBigCannonsCompact.cannonMountPlant(level, pos);
        if (cannon != null) {
            return cannon;
        }
        NamedComponent seat = VSSWCompact.vsswSeatPlant(level, pos);
        if (seat != null) {
            return seat;
        }
        return null;
    }
}

