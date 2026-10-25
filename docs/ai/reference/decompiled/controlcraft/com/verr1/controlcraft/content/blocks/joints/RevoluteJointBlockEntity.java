/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.simibubi.create.content.kinetics.base.DirectionalAxisKineticBlock
 *  com.simibubi.create.content.kinetics.base.DirectionalKineticBlock
 *  net.minecraft.core.BlockPos
 *  net.minecraft.core.Direction
 *  net.minecraft.core.Direction$Axis
 *  net.minecraft.world.level.block.entity.BlockEntityType
 *  net.minecraft.world.level.block.state.BlockState
 *  net.minecraft.world.level.block.state.properties.Property
 *  org.joml.AxisAngle4d
 *  org.joml.Quaterniond
 *  org.joml.Quaterniondc
 *  org.joml.Vector3d
 *  org.joml.Vector3dc
 *  org.valkyrienskies.core.apigame.constraints.VSAttachmentConstraint
 *  org.valkyrienskies.core.apigame.constraints.VSConstraint
 *  org.valkyrienskies.core.apigame.constraints.VSHingeOrientationConstraint
 */
package com.verr1.controlcraft.content.blocks.joints;

import com.simibubi.create.content.kinetics.base.DirectionalAxisKineticBlock;
import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock;
import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.content.blocks.joints.AbstractJointBlock;
import com.verr1.controlcraft.content.blocks.joints.AbstractJointBlockEntity;
import com.verr1.controlcraft.foundation.BlockEntityGetter;
import com.verr1.controlcraft.foundation.api.operatable.IFlippableJoint;
import com.verr1.controlcraft.utils.MinecraftUtils;
import com.verr1.controlcraft.utils.VSMathUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import org.joml.AxisAngle4d;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;
import org.joml.Vector3dc;
import org.valkyrienskies.core.apigame.constraints.VSAttachmentConstraint;
import org.valkyrienskies.core.apigame.constraints.VSConstraint;
import org.valkyrienskies.core.apigame.constraints.VSHingeOrientationConstraint;

public class RevoluteJointBlockEntity
extends AbstractJointBlockEntity
implements IFlippableJoint {
    public RevoluteJointBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
        this.registerConstraintKey("revolute");
        this.registerConstraintKey("attach");
    }

    @Override
    public void destroyConstraints() {
        if (this.f_58857_ == null || this.f_58857_.f_46443_) {
            return;
        }
        this.removeConstraint("revolute");
        this.removeConstraint("attach");
    }

    public Direction getJointDirection() {
        Direction unflipped = this.getJointDirectionUnflipped();
        return this.isFlipped() ? unflipped : unflipped.m_122424_();
    }

    private Direction getJointDirectionUnflipped() {
        Direction facing = (Direction)this.m_58900_().m_61143_((Property)DirectionalKineticBlock.FACING);
        Boolean align = (Boolean)this.m_58900_().m_61143_((Property)DirectionalAxisKineticBlock.AXIS_ALONG_FIRST_COORDINATE);
        if (facing.m_122434_() != Direction.Axis.X) {
            if (align.booleanValue()) {
                return Direction.EAST;
            }
            return facing.m_122434_() == Direction.Axis.Y ? Direction.SOUTH : Direction.UP;
        }
        if (align.booleanValue()) {
            return Direction.UP;
        }
        return Direction.SOUTH;
    }

    @Override
    public void bruteDirectionalConnectWith(BlockPos pos, Direction align, Direction forward) {
        if (this.f_58857_ == null || this.f_58857_.f_46443_) {
            return;
        }
        RevoluteJointBlockEntity otherHinge = BlockEntityGetter.getLevelBlockEntityAt(this.f_58857_, pos, RevoluteJointBlockEntity.class).orElse(null);
        if (otherHinge == null) {
            return;
        }
        Vector3d selfContact = this.getJointConnectorPosJOML();
        Vector3d otherContact = otherHinge.getJointConnectorPosJOML();
        Quaterniond selfRotation = new Quaterniond((Quaterniondc)VSMathUtils.getQuaternionOfPlacement(this.getJointDirection())).mul((Quaterniondc)new Quaterniond(new AxisAngle4d(Math.toRadians(90.0), 0.0, 0.0, 1.0)), new Quaterniond()).normalize();
        Quaterniond otherRotation = new Quaterniond((Quaterniondc)VSMathUtils.getQuaternionOfPlacement(otherHinge.getJointDirection().m_122424_())).mul((Quaterniondc)new Quaterniond(new AxisAngle4d(Math.toRadians(90.0), 0.0, 0.0, 1.0)), new Quaterniond()).normalize();
        long selfID = this.getShipOrGroundID();
        long otherID = otherHinge.getShipOrGroundID();
        VSHingeOrientationConstraint orientation = new VSHingeOrientationConstraint(selfID, otherID, 1.0E-20, (Quaterniondc)selfRotation, (Quaterniondc)otherRotation, 1.0E20);
        VSAttachmentConstraint attachment = new VSAttachmentConstraint(selfID, otherID, 1.0E-20, (Vector3dc)selfContact, (Vector3dc)otherContact, 1.0E20, 0.0);
        this.recreateConstraints(new VSConstraint[]{orientation, attachment});
    }

    public void recreateConstraints(VSConstraint ... joint) {
        if (this.f_58857_ == null || this.f_58857_.f_46443_) {
            return;
        }
        if (joint.length < 2) {
            ControlCraft.LOGGER.error("invalid constraint data for pivot joint");
            return;
        }
        this.overrideConstraint("revolute", joint[0]);
        this.overrideConstraint("attach", joint[1]);
    }

    @Override
    public Direction getAlign() {
        return this.getDirection();
    }

    @Override
    public Direction getForward() {
        return MinecraftUtils.getVerticalDirectionSimple(this.getDirection());
    }

    @Override
    public boolean isFlipped() {
        return (Boolean)this.m_58900_().m_61143_((Property)AbstractJointBlock.FLIPPED);
    }

    @Override
    public void setFlipped(boolean flipped) {
        MinecraftUtils.updateBlockState(this.f_58857_, this.m_58899_(), (BlockState)this.m_58900_().m_61124_((Property)AbstractJointBlock.FLIPPED, (Comparable)Boolean.valueOf(flipped)));
    }
}

