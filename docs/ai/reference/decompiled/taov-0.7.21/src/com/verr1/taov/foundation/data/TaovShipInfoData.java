package com.verr1.taov.foundation.data;

import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.NotNull;

public class TaovShipInfoData {
   public static final Serializer<TaovShipInfoData> SER = SerializeUtils.of(TaovShipInfoData::serialize, TaovShipInfoData::deserialize);
   @NotNull
   public final boolean mooring;
   @NotNull
   public final BlockPos harborPos;
   @NotNull
   public final String harborName;

   public TaovShipInfoData(@NotNull boolean mooring, @NotNull BlockPos harborPos, @NotNull String harborName) {
      this.mooring = Objects.requireNonNull(mooring);
      this.harborPos = Objects.requireNonNull(harborPos);
      this.harborName = Objects.requireNonNull(harborName);
   }

   public CompoundTag serialize() {
      return CompoundTagBuilder.create()
         .withCompound("mooring", SerializeUtils.BOOLEAN.serialize(this.mooring))
         .withLong("harborPos", this.harborPos.m_121878_())
         .withString("harborName", this.harborName)
         .build();
   }

   public static TaovShipInfoData deserialize(CompoundTag tag) {
      return new TaovShipInfoData(
         (Boolean)SerializeUtils.BOOLEAN.deserialize(tag.m_128469_("mooring")),
         BlockPos.m_122022_(tag.m_128454_("harborPos")),
         (String)SerializeUtils.STRING.deserialize(tag.m_128469_("harborName"))
      );
   }
}
