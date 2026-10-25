package com.verr1.taov.entities.npcs.crew;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import net.minecraft.nbt.CompoundTag;

public record CrewAttributes(double cleverness, double strength, double swiftness) {
   public static final Serializer<CrewAttributes> SER = SerializeUtils.of(CrewAttributes::serialize, CrewAttributes::deserialize);

   public CompoundTag serialize() {
      CompoundTag tag = new CompoundTag();
      tag.m_128347_("cleverness", this.cleverness);
      tag.m_128347_("strength", this.strength);
      tag.m_128347_("swiftness", this.swiftness);
      return tag;
   }

   public static CrewAttributes deserialize(CompoundTag tag) {
      return new CrewAttributes(tag.m_128459_("cleverness"), tag.m_128459_("strength"), tag.m_128459_("swiftness"));
   }

   public static CrewAttributes generateAttributes(double academy) {
      return new CrewAttributes((Math.random() * 0.4 + 0.6) * academy, (Math.random() * 0.4 + 0.6) * academy, (Math.random() * 0.4 + 0.6) * academy);
   }

   public static CrewAttributes getDefault() {
      return new CrewAttributes(10.0, 10.0, 10.0);
   }
}
