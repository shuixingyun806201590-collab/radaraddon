/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.block.IBE
 *  net.minecraft.world.item.context.BlockPlaceContext
 *  net.minecraft.world.level.block.Block
 *  net.minecraft.world.level.block.HorizontalDirectionalBlock
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockBehaviour$Properties
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraft.world.level.block.state.StateDefinition$Builder
 *  net.minecraft.world.level.block.state.properties.Property
 */
package com.verr1.controlcraft.content.links.computer;

import com.simibubi.create.foundation.block.IBE;
import com.verr1.controlcraft.content.links.computer.ComputerBlockEntity;
import com.verr1.controlcraft.registry.ControlCraftBlockEntities;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.Property;

public class ComputerBlock
extends HorizontalDirectionalBlock
implements IBE<ComputerBlockEntity> {
    public static final String ID = "computer";

    public ComputerBlock(BlockBehaviour.Properties p_52591_) {
        super(p_52591_);
    }

    public void m_7926_(StateDefinition.Builder<Block, BlockState> builder2) {
        builder2.m_61104_(new Property[]{f_54117_});
        super.m_7926_(builder2);
    }

    public BlockState m_5573_(BlockPlaceContext context) {
        return (BlockState)this.m_49966_().m_61124_((Property)f_54117_, (Comparable)context.m_8125_().m_122424_());
    }

    public Class<ComputerBlockEntity> getBlockEntityClass() {
        return ComputerBlockEntity.class;
    }

    public BlockEntityType<? extends ComputerBlockEntity> getBlockEntityType() {
        return (BlockEntityType)ControlCraftBlockEntities.COMPUTER_BLOCKENTITY.get();
    }
}

