/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.core.BlockPos
 *  net.minecraft.server.level.ServerLevel
 *  net.minecraft.world.entity.player.Player
 *  net.minecraft.world.level.block.state.BlockState
 */
package com.verr1.controlcraft.content.compact.tweak;

import com.verr1.controlcraft.foundation.cimulink.core.components.NamedComponent;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;

public interface ITweakedControllerComponentGetter {
    public NamedComponent tweakedControllerPlant(ServerLevel var1, BlockPos var2);

    public BlockState lecternBlock();

    public boolean tweakControllerInHand(Player var1);
}

