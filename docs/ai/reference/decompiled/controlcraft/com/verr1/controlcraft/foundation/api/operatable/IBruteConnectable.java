/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Direction
 */
package com.verr1.controlcraft.foundation.api.operatable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

public interface IBruteConnectable {
    public void bruteDirectionalConnectWith(BlockPos var1, Direction var2, Direction var3);

    public Direction getAlign();

    public Direction getForward();
}

