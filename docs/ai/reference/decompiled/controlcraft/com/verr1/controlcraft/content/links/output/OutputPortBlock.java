/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.gui.ScreenOpener
 *  net.minecraft.client.gui.screens.Screen
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Direction
 *  net.minecraft.world.level.BlockGetter
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockBehaviour$Properties
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraftforge.api.distmarker.Dist
 *  net.minecraftforge.api.distmarker.OnlyIn
 *  org.jetbrains.annotations.NotNull
 */
package com.verr1.controlcraft.content.links.output;

import com.simibubi.create.foundation.gui.ScreenOpener;
import com.verr1.controlcraft.content.gui.factory.CimulinkUIFactory;
import com.verr1.controlcraft.content.links.CimulinkBlock;
import com.verr1.controlcraft.content.links.output.OutputPortBlockEntity;
import com.verr1.controlcraft.registry.CimulinkBlockEntities;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.jetbrains.annotations.NotNull;

public class OutputPortBlock
extends CimulinkBlock<OutputPortBlockEntity> {
    public static final String ID = "output_link";

    public OutputPortBlock(BlockBehaviour.Properties p) {
        super(p);
    }

    @Override
    @OnlyIn(value=Dist.CLIENT)
    public void displayScreen(BlockPos p) {
        ScreenOpener.open((Screen)CimulinkUIFactory.createOutputScreen(p));
    }

    public boolean m_7899_(@NotNull BlockState p_60571_) {
        return true;
    }

    public int m_6378_(@NotNull BlockState state, @NotNull BlockGetter blockAccess, @NotNull BlockPos pos, @NotNull Direction side) {
        return this.getBlockEntityOptional(blockAccess, pos).map(OutputPortBlockEntity::getOutputSignal).orElse(0);
    }

    public Class<OutputPortBlockEntity> getBlockEntityClass() {
        return OutputPortBlockEntity.class;
    }

    public BlockEntityType<? extends OutputPortBlockEntity> getBlockEntityType() {
        return (BlockEntityType)CimulinkBlockEntities.OUTPUT_BLOCKENTITY.get();
    }
}

