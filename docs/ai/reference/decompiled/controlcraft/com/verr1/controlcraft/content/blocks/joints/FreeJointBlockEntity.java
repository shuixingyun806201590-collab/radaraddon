/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Direction
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockState
 *  org.joml.Vector3d
 *  org.joml.Vector3dc
 *  org.valkyrienskies.core.apigame.constraints.VSAttachmentConstraint
 *  org.valkyrienskies.core.apigame.constraints.VSConstraint
 */
package com.verr1.controlcraft.content.blocks.joints;

import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.content.blocks.joints.AbstractJointBlockEntity;
import com.verr1.controlcraft.foundation.BlockEntityGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.apigame.constraints.VSAttachmentConstraint;
import org.valkyrienskies.core.apigame.constraints.VSConstraint;

public class FreeJointBlockEntity
extends AbstractJointBlockEntity {
    public FreeJointBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
        this.registerConstraintKey("fix");
    }

    @Override
    public void destroyConstraints() {
        this.removeConstraint("fix");
    }

    @Override
    public void bruteDirectionalConnectWith(BlockPos pos, Direction align, Direction forward) {
        if (this.f_58857_ == null || this.f_58857_.f_46443_) {
            return;
        }
        FreeJointBlockEntity otherHinge = BlockEntityGetter.getLevelBlockEntityAt(this.f_58857_, pos, FreeJointBlockEntity.class).orElse(null);
        if (otherHinge == null) {
            return;
        }
        Vector3d selfContact = this.getJointConnectorPosJOML();
        Vector3d otherContact = otherHinge.getJointConnectorPosJOML();
        long selfID = this.getShipOrGroundID();
        long otherID = otherHinge.getShipOrGroundID();
        VSAttachmentConstraint attachment = new VSAttachmentConstraint(selfID, otherID, 1.0E-20, (Vector3dc)selfContact, (Vector3dc)otherContact, 1.0E20, 0.0);
        this.recreateConstraints(new VSConstraint[]{attachment});
    }

    public void recreateConstraints(VSConstraint ... joint) {
        if (this.f_58857_ == null || this.f_58857_.f_46443_) {
            return;
        }
        if (joint.length == 0) {
            ControlCraft.LOGGER.error("invalid constraint data for free joint");
            return;
        }
        this.overrideConstraint("fix", joint[0]);
    }

    @Override
    public Direction getAlign() {
        return null;
    }

    @Override
    public Direction getForward() {
        return null;
    }
}

