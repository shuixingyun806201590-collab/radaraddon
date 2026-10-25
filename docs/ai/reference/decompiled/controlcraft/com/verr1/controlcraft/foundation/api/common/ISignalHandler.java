/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Direction
 *  net.minecraft.world.level.Level
 *  net.minecraft.world.level.block.Block
 *  net.minecraft.world.level.block.state.BlockState
 */
package com.verr1.controlcraft.foundation.api.common;

import com.verr1.controlcraft.foundation.api.common.ISignalAcceptor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

public interface ISignalHandler
extends ISignalAcceptor {
    public void accept(Level var1, BlockState var2, BlockPos var3, Direction var4, int var5);

    @Override
    default public void onNeighborChanged(BlockState state, Level worldIn, BlockPos pos, Block blockIn, BlockPos fromPos, boolean isMoving) {
        if (worldIn.f_46443_) {
            return;
        }
        Direction direction = Direction.m_122378_((int)(fromPos.m_123341_() - pos.m_123341_()), (int)(fromPos.m_123342_() - pos.m_123342_()), (int)(fromPos.m_123343_() - pos.m_123343_()));
        if (direction == null) {
            return;
        }
        this.accept(worldIn, state, pos, direction, worldIn.m_277185_(fromPos, direction));
    }
}

