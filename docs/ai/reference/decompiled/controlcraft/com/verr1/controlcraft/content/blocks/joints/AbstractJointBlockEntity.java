/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.core.BlockPos
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockState
 *  org.joml.Vector3d
 *  org.joml.Vector3dc
 */
package com.verr1.controlcraft.content.blocks.joints;

import com.verr1.controlcraft.content.blocks.ShipConnectorBlockEntity;
import com.verr1.controlcraft.content.blocks.joints.AbstractJointBlock;
import com.verr1.controlcraft.foundation.api.operatable.IAdjustableJoint;
import com.verr1.controlcraft.foundation.api.operatable.IBruteConnectable;
import com.verr1.controlcraft.foundation.api.operatable.IConstraintHolder;
import com.verr1.controlcraft.foundation.type.JointLevel;
import com.verr1.controlcraft.foundation.vsapi.ValkyrienSkies;
import com.verr1.controlcraft.utils.MinecraftUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3d;
import org.joml.Vector3dc;

public abstract class AbstractJointBlockEntity
extends ShipConnectorBlockEntity
implements IConstraintHolder,
IAdjustableJoint,
IBruteConnectable {
    public AbstractJointBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public JointLevel getAdjustment() {
        return (JointLevel)((Object)this.m_58900_().m_61143_(AbstractJointBlock.LEVEL));
    }

    protected Vector3d getJointConnectorPosJOML() {
        return ValkyrienSkies.set(new Vector3d(), this.m_58899_().m_252807_()).fma(-0.5, (Vector3dc)this.frontLocal()).fma(this.getAdjustment().length(), (Vector3dc)this.frontLocal());
    }

    @Override
    public void setAdjustment(JointLevel level) {
        MinecraftUtils.updateBlockState(this.f_58857_, this.m_58899_(), (BlockState)this.m_58900_().m_61124_(AbstractJointBlock.LEVEL, (Comparable)((Object)level)));
    }
}

