/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.nbt.Tag
 *  org.valkyrienskies.core.apigame.constraints.VSAttachmentConstraint
 *  org.valkyrienskies.core.apigame.constraints.VSConstraint
 *  org.valkyrienskies.core.apigame.constraints.VSConstraintType
 *  org.valkyrienskies.core.apigame.constraints.VSFixedOrientationConstraint
 *  org.valkyrienskies.core.apigame.constraints.VSHingeOrientationConstraint
 *  org.valkyrienskies.core.apigame.constraints.VSSlideConstraint
 */
package com.verr1.controlcraft.foundation.data.constraint;

import com.verr1.controlcraft.utils.SerializeUtils;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import org.valkyrienskies.core.apigame.constraints.VSAttachmentConstraint;
import org.valkyrienskies.core.apigame.constraints.VSConstraint;
import org.valkyrienskies.core.apigame.constraints.VSConstraintType;
import org.valkyrienskies.core.apigame.constraints.VSFixedOrientationConstraint;
import org.valkyrienskies.core.apigame.constraints.VSHingeOrientationConstraint;
import org.valkyrienskies.core.apigame.constraints.VSSlideConstraint;

public record ConstraintSerializable(VSConstraint constraint) {
    public static ConstraintSerializable deserialize(CompoundTag tag) {
        String type = tag.m_128461_("type");
        VSAttachmentConstraint joint = switch (VSConstraintType.valueOf((String)type)) {
            case VSConstraintType.ATTACHMENT -> SerializeUtils.ATTACH.deserialize(tag.m_128469_("nbt"));
            case VSConstraintType.FIXED_ORIENTATION -> SerializeUtils.FIXED_ORIENT.deserialize(tag.m_128469_("nbt"));
            case VSConstraintType.HINGE_ORIENTATION -> SerializeUtils.ORIENT.deserialize(tag.m_128469_("nbt"));
            case VSConstraintType.SLIDE -> SerializeUtils.SLIDE.deserialize(tag.m_128469_("nbt"));
            default -> throw new IllegalStateException("Unexpected value: " + type);
        };
        return new ConstraintSerializable((VSConstraint)joint);
    }

    public CompoundTag serialize() {
        CompoundTag tag = new CompoundTag();
        tag.m_128359_("type", this.constraint.getConstraintType().name());
        CompoundTag constraintTag = switch (this.constraint.getConstraintType()) {
            case VSConstraintType.ATTACHMENT -> SerializeUtils.ATTACH.serialize((VSAttachmentConstraint)this.constraint);
            case VSConstraintType.FIXED_ORIENTATION -> SerializeUtils.FIXED_ORIENT.serialize((VSFixedOrientationConstraint)this.constraint);
            case VSConstraintType.HINGE_ORIENTATION -> SerializeUtils.ORIENT.serialize((VSHingeOrientationConstraint)this.constraint);
            case VSConstraintType.SLIDE -> SerializeUtils.SLIDE.serialize((VSSlideConstraint)this.constraint);
            default -> throw new IllegalStateException("Unexpected value: " + this.constraint.getConstraintType().name());
        };
        tag.m_128365_("nbt", (Tag)constraintTag);
        return tag;
    }
}

