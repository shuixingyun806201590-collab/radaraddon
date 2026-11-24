package com.verr1.taov.foundation.data;

import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import java.util.Objects;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.NotNull;

public class TaovSafeSpotData {
   public static final Serializer<TaovSafeSpotData> SER = SerializeUtils.of(TaovSafeSpotData::serialize, TaovSafeSpotData::deserialize);
   public int range;
   @NotNull
   public String name;
   public int harborLevel;

   public TaovSafeSpotData(int range, @NotNull String name, int harborLevel) {
      this.range = range;
      this.name = Objects.requireNonNull(name);
      this.harborLevel = harborLevel;
   }

   public CompoundTag serialize() {
      return CompoundTagBuilder.create()
         .withCompound("range", SerializeUtils.INT.serialize(this.range))
         .withString("name", this.name)
         .withCompound("harborLevel", SerializeUtils.INT.serialize(this.harborLevel))
         .build();
   }

   public static TaovSafeSpotData deserialize(CompoundTag tag) {
      return new TaovSafeSpotData(
         (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("range")),
         (String)SerializeUtils.STRING.deserialize(tag.m_128469_("name")),
         (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("harborLevel"))
      );
   }

   public static TaovSafeSpotData getDefault() {
      return new TaovSafeSpotData(210, "default", 1);
   }
}
