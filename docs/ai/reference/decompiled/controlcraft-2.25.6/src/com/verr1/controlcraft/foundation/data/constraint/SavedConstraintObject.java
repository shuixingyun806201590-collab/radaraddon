package com.verr1.controlcraft.foundation.data.constraint;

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
      tag.m_128365_("key", this.key.serialize());
      tag.m_128365_("constrain", (Tag)Optional.ofNullable(this.constrain()).map(ConstraintSerializable::serialize).orElse(new CompoundTag()));
      return tag;
   }
}
