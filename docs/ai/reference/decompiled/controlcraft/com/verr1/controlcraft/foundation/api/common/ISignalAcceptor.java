/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Direction
 *  net.minecraft.world.level.Level
 *  net.minecraft.world.level.block.Block
 *  net.minecraft.world.level.block.entity.BlockEntity
 *  net.minecraft.world.level.block.state.BlockState
 */
package com.verr1.controlcraft.foundation.api.common;

import com.verr1.controlcraft.foundation.redstone.IReceiver;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public interface ISignalAcceptor {
    default public void onNeighborChanged(BlockState state, Level worldIn, BlockPos pos, Block blockIn, BlockPos fromPos, boolean isMoving) {
        if (worldIn.f_46443_) {
            return;
        }
        Direction direction = Direction.m_122378_((int)(fromPos.m_123341_() - pos.m_123341_()), (int)(fromPos.m_123342_() - pos.m_123342_()), (int)(fromPos.m_123343_() - pos.m_123343_()));
        if (direction == null) {
            return;
        }
        BlockEntity blockEntity = worldIn.m_7702_(pos);
        if (!(blockEntity instanceof IReceiver)) {
            return;
        }
        IReceiver device = (IReceiver)blockEntity;
        device.receiver().accept(worldIn.m_277185_(pos.m_121945_(direction), direction), direction);
    }
}

