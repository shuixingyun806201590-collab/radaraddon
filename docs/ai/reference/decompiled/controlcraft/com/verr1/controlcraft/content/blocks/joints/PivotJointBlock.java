/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.foundation.block.IBE
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockBehaviour$Properties
 */
package com.verr1.controlcraft.content.blocks.joints;

import com.simibubi.create.foundation.block.IBE;
import com.verr1.controlcraft.content.blocks.joints.AbstractJointBlock;
import com.verr1.controlcraft.content.blocks.joints.PivotJointBlockEntity;
import com.verr1.controlcraft.registry.ControlCraftBlockEntities;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;

public class PivotJointBlock
extends AbstractJointBlock
implements IBE<PivotJointBlockEntity> {
    public static final String ID = "pivot";

    public PivotJointBlock(BlockBehaviour.Properties properties) {
        super(properties);
    }

    public Class<PivotJointBlockEntity> getBlockEntityClass() {
        return PivotJointBlockEntity.class;
    }

    public BlockEntityType<? extends PivotJointBlockEntity> getBlockEntityType() {
        return (BlockEntityType)ControlCraftBlockEntities.PIVOT_JOINT_BLOCKENTITY.get();
    }
}

