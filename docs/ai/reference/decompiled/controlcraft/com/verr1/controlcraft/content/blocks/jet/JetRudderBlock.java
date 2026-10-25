/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.block.IBE
 *  net.minecraft.core.Direction
 *  net.minecraft.world.item.context.BlockPlaceContext
 *  net.minecraft.world.level.block.Block
 *  net.minecraft.world.level.block.DirectionalBlock
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockBehaviour$Properties
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraft.world.level.block.state.StateDefinition$Builder
 *  net.minecraft.world.level.block.state.properties.Property
 *  org.jetbrains.annotations.Nullable
 */
package com.verr1.controlcraft.content.blocks.jet;

import com.simibubi.create.foundation.block.IBE;
import com.verr1.controlcraft.content.blocks.jet.JetRudderBlockEntity;
import com.verr1.controlcraft.registry.ControlCraftBlockEntities;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.Property;
import org.jetbrains.annotations.Nullable;

public class JetRudderBlock
extends DirectionalBlock
implements IBE<JetRudderBlockEntity> {
    public static final String ID = "jet_rudder";

    public JetRudderBlock(BlockBehaviour.Properties p_52591_) {
        super(p_52591_);
    }

    protected void m_7926_(StateDefinition.Builder<Block, BlockState> builder2) {
        builder2.m_61104_(new Property[]{f_52588_});
        super.m_7926_(builder2);
    }

    @Nullable
    public BlockState m_5573_(BlockPlaceContext context) {
        Direction face = context.m_43719_();
        if (context.m_43723_() != null && context.m_43723_().m_6144_()) {
            face = face.m_122424_();
        }
        return (BlockState)this.m_49966_().m_61124_((Property)f_52588_, (Comparable)face);
    }

    public Class<JetRudderBlockEntity> getBlockEntityClass() {
        return JetRudderBlockEntity.class;
    }

    public BlockEntityType<? extends JetRudderBlockEntity> getBlockEntityType() {
        return (BlockEntityType)ControlCraftBlockEntities.JET_RUDDER_BLOCKENTITY.get();
    }
}

