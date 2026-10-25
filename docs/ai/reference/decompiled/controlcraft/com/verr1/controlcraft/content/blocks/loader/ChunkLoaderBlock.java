/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.block.IBE
 *  net.minecraft.core.BlockPos
 *  net.minecraft.world.item.context.BlockPlaceContext
 *  net.minecraft.world.level.Level
 *  net.minecraft.world.level.block.Block
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockBehaviour$Properties
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraft.world.level.block.state.StateDefinition$Builder
 *  net.minecraft.world.level.block.state.properties.BlockStateProperties
 *  net.minecraft.world.level.block.state.properties.DirectionProperty
 *  net.minecraft.world.level.block.state.properties.Property
 */
package com.verr1.controlcraft.content.blocks.loader;

import com.simibubi.create.foundation.block.IBE;
import com.verr1.controlcraft.content.blocks.loader.ChunkLoaderBlockEntity;
import com.verr1.controlcraft.registry.ControlCraftBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.Property;

public class ChunkLoaderBlock
extends Block
implements IBE<ChunkLoaderBlockEntity> {
    public static final String ID = "chunk_loader";
    public static final DirectionProperty HORIZONTAL_FACING = BlockStateProperties.f_61374_;

    public ChunkLoaderBlock(BlockBehaviour.Properties properties) {
        super(properties);
    }

    public void m_7926_(StateDefinition.Builder<Block, BlockState> builder2) {
        builder2.m_61104_(new Property[]{HORIZONTAL_FACING});
        super.m_7926_(builder2);
    }

    public BlockState m_5573_(BlockPlaceContext context) {
        if (context.m_43723_() != null && context.m_43723_().m_6144_()) {
            return (BlockState)this.m_49966_().m_61124_((Property)HORIZONTAL_FACING, (Comparable)context.m_8125_().m_122424_());
        }
        return (BlockState)this.m_49966_().m_61124_((Property)HORIZONTAL_FACING, (Comparable)context.m_8125_());
    }

    public Class<ChunkLoaderBlockEntity> getBlockEntityClass() {
        return ChunkLoaderBlockEntity.class;
    }

    public void m_6810_(BlockState state, Level worldIn, BlockPos pos, BlockState newState, boolean isMoving) {
        IBE.onRemove((BlockState)state, (Level)worldIn, (BlockPos)pos, (BlockState)newState);
    }

    public BlockEntityType<? extends ChunkLoaderBlockEntity> getBlockEntityType() {
        return (BlockEntityType)ControlCraftBlockEntities.CHUNK_LOADER_BLOCKENTITY.get();
    }
}

