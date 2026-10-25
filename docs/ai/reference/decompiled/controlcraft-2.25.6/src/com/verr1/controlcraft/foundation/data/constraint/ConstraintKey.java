package com.verr1.controlcraft.foundation.data.constraint;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;

public record ConstraintKey(BlockPos pos, String dimension, String name) {
   @Override
   public int hashCode() {
      return this.pos.hashCode();
   }

   @Override
   public boolean equals(Object o) {
      return !(o instanceof ConstraintKey key) ? false : key.pos.equals(this.pos) && key.dimension.equals(this.dimension) && key.name.equals(this.name);
   }

   public CompoundTag serialize() {
      CompoundTag tag = new CompoundTag();
      tag.m_128356_("pos", this.pos.m_121878_());
      tag.m_128359_("type", this.name);
      tag.m_128359_("level", this.dimension);
      return tag;
   }

   public static ConstraintKey deserialize(CompoundTag tag) {
      BlockPos pos = BlockPos.m_122022_(tag.m_128454_("pos"));
      String level = tag.m_128461_("level");
      String name = tag.m_128461_("type");
      return new ConstraintKey(pos, level, name);
   }
}
