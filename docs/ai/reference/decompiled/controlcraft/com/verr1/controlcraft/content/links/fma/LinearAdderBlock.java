/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.gui.ScreenOpener
 *  net.minecraft.client.gui.screens.Screen
 *  net.minecraft.core.BlockPos
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockBehaviour$Properties
 *  net.minecraftforge.api.distmarker.Dist
 *  net.minecraftforge.api.distmarker.OnlyIn
 */
package com.verr1.controlcraft.content.links.fma;

import com.simibubi.create.foundation.gui.ScreenOpener;
import com.verr1.controlcraft.content.gui.factory.CimulinkUIFactory;
import com.verr1.controlcraft.content.links.CimulinkBlock;
import com.verr1.controlcraft.content.links.fma.LinearAdderBlockEntity;
import com.verr1.controlcraft.registry.CimulinkBlockEntities;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;

public class LinearAdderBlock
extends CimulinkBlock<LinearAdderBlockEntity> {
    public static final String ID = "fma";

    public LinearAdderBlock(BlockBehaviour.Properties p) {
        super(p);
    }

    @Override
    @OnlyIn(value=Dist.CLIENT)
    public void displayScreen(BlockPos p) {
        ScreenOpener.open((Screen)CimulinkUIFactory.createFMAScreen(p));
    }

    public Class<LinearAdderBlockEntity> getBlockEntityClass() {
        return LinearAdderBlockEntity.class;
    }

    public BlockEntityType<? extends LinearAdderBlockEntity> getBlockEntityType() {
        return (BlockEntityType)CimulinkBlockEntities.FMA_BLOCKENTITY.get();
    }
}

