/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.nbt.CompoundTag
 *  net.minecraft.nbt.Tag
 *  org.jetbrains.annotations.NotNull
 *  org.jetbrains.annotations.Nullable
 *  org.valkyrienskies.core.apigame.constraints.VSConstraint
 */
package com.verr1.controlcraft.foundation.data.constraint;

import com.verr1.controlcraft.foundation.data.constraint.ConstraintKey;
import com.verr1.controlcraft.foundation.data.constraint.ConstraintSerializable;
import java.util.Optional;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.valkyrienskies.core.apigame.constraints.VSConstraint;

public record SavedConstraintObject(@NotNull ConstraintKey key, @Nullable ConstraintSerializable constrain) {
    @Nullable
    public VSConstraint getConstraint() {
        return Optional.ofNullable(this.constrain()).map(ConstraintSerializable::constraint).orElse(null);
    }

    public static SavedConstraintObject deserialize(CompoundTag tag) {
        return new SavedConstraintObject(ConstraintKey.deserialize(tag.m_128469_("key")), ConstraintSerializable.deserialize(tag.m_128469_("constrain")));
    }

    public CompoundTag serialize() {
        CompoundTag tag = new CompoundTag();
        tag.m_128365_("key", (Tag)this.key.serialize());
        tag.m_128365_("constrain", (Tag)Optional.ofNullable(this.constrain()).map(ConstraintSerializable::serialize).orElse(new CompoundTag()));
        return tag;
    }
}

