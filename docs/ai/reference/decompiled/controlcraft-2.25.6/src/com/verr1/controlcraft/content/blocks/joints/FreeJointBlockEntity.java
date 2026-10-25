package com.verr1.controlcraft.content.blocks.joints;

import com.verr1.controlcraft.ControlCraft;
import com.verr1.controlcraft.foundation.BlockEntityGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;
import org.joml.Vector3dc;
import org.valkyrienskies.core.apigame.constraints.VSAttachmentConstraint;
import org.valkyrienskies.core.apigame.constraints.VSConstraint;

public class FreeJointBlockEntity extends AbstractJointBlockEntity {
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
      if (this.f_58857_ != null && !this.f_58857_.f_46443_) {
         FreeJointBlockEntity otherHinge = BlockEntityGetter.getLevelBlockEntityAt(this.f_58857_, pos, FreeJointBlockEntity.class).orElse(null);
         if (otherHinge != null) {
            Vector3dc selfContact = this.getJointConnectorPosJOML();
            Vector3dc otherContact = otherHinge.getJointConnectorPosJOML();
            long selfID = this.getShipOrGroundID();
            long otherID = otherHinge.getShipOrGroundID();
            VSAttachmentConstraint attachment = new VSAttachmentConstraint(selfID, otherID, 1.0E-20, selfContact, otherContact, 1.0E20, 0.0);
            this.recreateConstraints(attachment);
         }
      }
   }

   public void recreateConstraints(@NotNull VSConstraint... joint) {
      if (this.f_58857_ != null && !this.f_58857_.f_46443_) {
         if (joint.length == 0) {
            ControlCraft.LOGGER.error("invalid constraint data for free joint");
         } else {
            this.overrideConstraint("fix", joint[0]);
         }
      }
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
