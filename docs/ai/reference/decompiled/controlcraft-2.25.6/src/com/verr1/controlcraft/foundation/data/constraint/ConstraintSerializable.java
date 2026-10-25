package com.verr1.controlcraft.foundation.data.constraint;

import com.verr1.controlcraft.utils.SerializeUtils;
import net.minecraft.nbt.CompoundTag;
import org.valkyrienskies.core.apigame.constraints.VSAttachmentConstraint;
import org.valkyrienskies.core.apigame.constraints.VSConstraint;
import org.valkyrienskies.core.apigame.constraints.VSConstraintType;
import org.valkyrienskies.core.apigame.constraints.VSFixedOrientationConstraint;
import org.valkyrienskies.core.apigame.constraints.VSHingeOrientationConstraint;
import org.valkyrienskies.core.apigame.constraints.VSSlideConstraint;

public record ConstraintSerializable(VSConstraint constraint) {
   public static ConstraintSerializable deserialize(CompoundTag tag) {
      String type = tag.m_128461_("type");

      VSConstraint joint = (VSConstraint)(switch (VSConstraintType.valueOf(type)) {
         case ATTACHMENT -> (VSAttachmentConstraint)SerializeUtils.ATTACH.deserialize(tag.m_128469_("nbt"));
         case FIXED_ORIENTATION -> (VSFixedOrientationConstraint)SerializeUtils.FIXED_ORIENT.deserialize(tag.m_128469_("nbt"));
         case HINGE_ORIENTATION -> (VSHingeOrientationConstraint)SerializeUtils.ORIENT.deserialize(tag.m_128469_("nbt"));
         case SLIDE -> (VSSlideConstraint)SerializeUtils.SLIDE.deserialize(tag.m_128469_("nbt"));
         default -> throw new IllegalStateException("Unexpected value: " + type);
      });
      return new ConstraintSerializable(joint);
   }

   public CompoundTag serialize() {
      CompoundTag tag = new CompoundTag();
      tag.m_128359_("type", this.constraint.getConstraintType().name());

      CompoundTag constraintTag = switch (this.constraint.getConstraintType()) {
         case ATTACHMENT -> SerializeUtils.ATTACH.serialize((VSAttachmentConstraint)this.constraint);
         case FIXED_ORIENTATION -> SerializeUtils.FIXED_ORIENT.serialize((VSFixedOrientationConstraint)this.constraint);
         case HINGE_ORIENTATION -> SerializeUtils.ORIENT.serialize((VSHingeOrientationConstraint)this.constraint);
         case SLIDE -> SerializeUtils.SLIDE.serialize((VSSlideConstraint)this.constraint);
         default -> throw new IllegalStateException("Unexpected value: " + this.constraint.getConstraintType().name());
      };
      tag.m_128365_("nbt", constraintTag);
      return tag;
   }
}
