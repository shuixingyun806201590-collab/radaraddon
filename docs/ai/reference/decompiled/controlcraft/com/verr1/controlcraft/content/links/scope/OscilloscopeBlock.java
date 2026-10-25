/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.gui.ScreenOpener
 *  net.minecraft.client.gui.screens.Screen
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Direction
 *  net.minecraft.world.item.context.BlockPlaceContext
 *  net.minecraft.world.level.BlockGetter
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockBehaviour$Properties
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraft.world.level.block.state.properties.Property
 *  net.minecraft.world.phys.shapes.CollisionContext
 *  net.minecraft.world.phys.shapes.VoxelShape
 *  net.minecraftforge.api.distmarker.Dist
 *  net.minecraftforge.api.distmarker.OnlyIn
 *  org.jetbrains.annotations.NotNull
 */
package com.verr1.controlcraft.content.links.scope;

import com.simibubi.create.foundation.gui.ScreenOpener;
import com.verr1.controlcraft.content.gui.screens.OscilloscopeScreen;
import com.verr1.controlcraft.content.links.CimulinkBlock;
import com.verr1.controlcraft.content.links.scope.OscilloscopeBlockEntity;
import com.verr1.controlcraft.registry.CimulinkBlockEntities;
import com.verr1.controlcraft.registry.ControlCraftShapes;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.api.distmarker.OnlyIn;
import org.jetbrains.annotations.NotNull;

public class OscilloscopeBlock
extends CimulinkBlock<OscilloscopeBlockEntity> {
    public static final String ID = "scope";

    public OscilloscopeBlock(BlockBehaviour.Properties p) {
        super(p);
    }

    @Override
    @OnlyIn(value=Dist.CLIENT)
    public void displayScreen(BlockPos p) {
        ScreenOpener.open((Screen)new OscilloscopeScreen(p));
    }

    public Class<OscilloscopeBlockEntity> getBlockEntityClass() {
        return OscilloscopeBlockEntity.class;
    }

    @Override
    @NotNull
    public VoxelShape m_5940_(BlockState state, BlockGetter worldIn, BlockPos pos, CollisionContext context) {
        return ControlCraftShapes.SCOPE_SHAPE_FACE.get(((Direction)state.m_61143_((Property)f_52588_)).m_122424_());
    }

    @Override
    public BlockState m_5573_(BlockPlaceContext context) {
        Direction nearestLookingDirection = context.m_7820_();
        return (BlockState)this.m_49966_().m_61124_((Property)f_52588_, (Comparable)nearestLookingDirection);
    }

    public BlockEntityType<? extends OscilloscopeBlockEntity> getBlockEntityType() {
        return (BlockEntityType)CimulinkBlockEntities.SCOPE_BLOCKENTITY.get();
    }
}

