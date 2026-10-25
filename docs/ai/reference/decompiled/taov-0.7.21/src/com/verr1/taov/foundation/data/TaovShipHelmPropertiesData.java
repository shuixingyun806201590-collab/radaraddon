package com.verr1.taov.foundation.data;

import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import java.util.Objects;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.NotNull;

public class TaovShipHelmPropertiesData {
   public static final Serializer<TaovShipHelmPropertiesData> SER = SerializeUtils.of(
      TaovShipHelmPropertiesData::serialize, TaovShipHelmPropertiesData::deserialize
   );
   @NotNull
   public int floaterNum;

   public TaovShipHelmPropertiesData(@NotNull int floaterNum) {
      this.floaterNum = Objects.requireNonNull(floaterNum);
   }

   public CompoundTag serialize() {
      return CompoundTagBuilder.create().withCompound("floaterNum", SerializeUtils.INT.serialize(this.floaterNum)).build();
   }

   public static TaovShipHelmPropertiesData deserialize(CompoundTag tag) {
      return new TaovShipHelmPropertiesData((Integer)SerializeUtils.INT.deserialize(tag.m_128469_("floaterNum")));
   }

   public void setFloaterNum(int num) {
      this.floaterNum = num;
   }
}
