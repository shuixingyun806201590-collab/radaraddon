package com.verr1.controlcraft.foundation.cimulink.game.circuit;

import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.NotNull;

public record ComponentNbt(String componentName, Summary componentTag) {
   public CompoundTag serialize() {
      return CompoundTagBuilder.create()
         .withCompound("name", SerializeUtils.STRING.serialize(this.componentName))
         .withCompound("summary", this.componentTag.serialize())
         .build();
   }

   public static ComponentNbt deserialize(CompoundTag tag) {
      return new ComponentNbt(SerializeUtils.STRING.deserialize(tag.m_128469_("name")), Summary.deserialize(tag.m_128469_("summary")));
   }

   @NotNull
   @Override
   public String toString() {
      return String.format("[name: %s |data: %s]", this.componentName, this.componentTag);
   }
}
