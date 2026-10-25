package com.verr1.controlcraft.content.blocks.joints;

import com.simibubi.create.content.kinetics.base.DirectionalAxisKineticBlock;
import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock;
import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.foundation.BlockEntityGetter;
import com.verr1.controlcraft.foundation.api.operatable.IFlippableJoint;
import com.verr1.controlcraft.utils.MinecraftUtils;
import com.verr1.controlcraft.utils.VSMathUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.AxisAngle4d;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3dc;
import org.valkyrienskies.core.apigame.constraints.VSAttachmentConstraint;
import org.valkyrienskies.core.apigame.constraints.VSConstraint;
import org.valkyrienskies.core.apigame.constraints.VSHingeOrientationConstraint;

public class RevoluteJointBlockEntity extends AbstractJointBlockEntity implements IFlippableJoint {
   public RevoluteJointBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
      super(type, pos, state);
      this.registerConstraintKey("revolute");
      this.registerConstraintKey("attach");
   }

   @Override
   public void destroyConstraints() {
      if (this.f_58857_ != null && !this.f_58857_.f_46443_) {
         this.removeConstraint("revolute");
         this.removeConstraint("attach");
      }
   }

   public Direction getJointDirection() {
      Direction unflipped = this.getJointDirectionUnflipped();
      return this.isFlipped() ? unflipped : unflipped.m_122424_();
   }

   private Direction getJointDirectionUnflipped() {
      Direction facing = (Direction)this.m_58900_().m_61143_(DirectionalKineticBlock.FACING);
      Boolean align = (Boolean)this.m_58900_().m_61143_(DirectionalAxisKineticBlock.AXIS_ALONG_FIRST_COORDINATE);
      if (facing.m_122434_() != Axis.X) {
         if (align) {
            return Direction.EAST;
         } else {
            return facing.m_122434_() == Axis.Y ? Direction.SOUTH : Direction.UP;
         }
      } else {
         return align ? Direction.UP : Direction.SOUTH;
      }
   }

   @Override
   public void bruteDirectionalConnectWith(BlockPos pos, Direction align, Direction forward) {
      if (this.f_58857_ != null && !this.f_58857_.f_46443_) {
         RevoluteJointBlockEntity otherHinge = BlockEntityGetter.getLevelBlockEntityAt(this.f_58857_, pos, RevoluteJointBlockEntity.class).orElse(null);
         if (otherHinge != null) {
            Vector3dc selfContact = this.getJointConnectorPosJOML();
            Vector3dc otherContact = otherHinge.getJointConnectorPosJOML();
            Quaterniondc selfRotation = new Quaterniond(VSMathUtils.getQuaternionOfPlacement(this.getJointDirection()))
               .mul(new Quaterniond(new AxisAngle4d(Math.toRadians(90.0), 0.0, 0.0, 1.0)), new Quaterniond())
               .normalize();
            Quaterniondc otherRotation = new Quaterniond(VSMathUtils.getQuaternionOfPlacement(otherHinge.getJointDirection().m_122424_()))
               .mul(new Quaterniond(new AxisAngle4d(Math.toRadians(90.0), 0.0, 0.0, 1.0)), new Quaterniond())
               .normalize();
            long selfID = this.getShipOrGroundID();
            long otherID = otherHinge.getShipOrGroundID();
            VSHingeOrientationConstraint orientation = new VSHingeOrientationConstraint(selfID, otherID, 1.0E-20, selfRotation, otherRotation, 1.0E20);
            VSAttachmentConstraint attachment = new VSAttachmentConstraint(selfID, otherID, 1.0E-20, selfContact, otherContact, 1.0E20, 0.0);
            this.recreateConstraints(orientation, attachment);
         }
      }
   }

   public void recreateConstraints(VSConstraint... joint) {
      if (this.f_58857_ != null && !this.f_58857_.f_46443_) {
         if (joint.length < 2) {
            ControlCraft.LOGGER.error("invalid constraint data for pivot joint");
         } else {
            this.overrideConstraint("revolute", joint[0]);
            this.overrideConstraint("attach", joint[1]);
         }
      }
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
      return (Boolean)this.m_58900_().m_61143_(AbstractJointBlock.FLIPPED);
   }

   @Override
   public void setFlipped(boolean flipped) {
      MinecraftUtils.updateBlockState(this.f_58857_, this.m_58899_(), (BlockState)this.m_58900_().m_61124_(AbstractJointBlock.FLIPPED, flipped));
   }
}
