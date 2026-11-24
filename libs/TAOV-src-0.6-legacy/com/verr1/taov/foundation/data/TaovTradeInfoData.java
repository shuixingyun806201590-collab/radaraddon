package com.verr1.taov.foundation.data;

import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.NotNull;

public class TaovTradeInfoData {
   public static final Serializer<TaovTradeInfoData> SER = SerializeUtils.of(TaovTradeInfoData::serialize, TaovTradeInfoData::deserialize);
   @NotNull
   public final double phaseS;
   @NotNull
   public final double rotS;
   @NotNull
   public final double phaseC;
   @NotNull
   public final double rotC;
   @NotNull
   public final double phaseR;
   @NotNull
   public final double rotR;

   public TaovTradeInfoData(
      @NotNull double phaseS, @NotNull double rotS, @NotNull double phaseC, @NotNull double rotC, @NotNull double phaseR, @NotNull double rotR
   ) {
      this.phaseS = phaseS;
      this.rotS = rotS;
      this.phaseC = phaseC;
      this.rotC = rotC;
      this.phaseR = phaseR;
      this.rotR = rotR;
   }

   public CompoundTag serialize() {
      return CompoundTagBuilder.create()
         .withCompound("PhaseS", SerializeUtils.DOUBLE.serialize(this.phaseS))
         .withCompound("RotS", SerializeUtils.DOUBLE.serialize(this.rotS))
         .withCompound("PhaseC", SerializeUtils.DOUBLE.serialize(this.phaseC))
         .withCompound("RotC", SerializeUtils.DOUBLE.serialize(this.rotC))
         .withCompound("PhaseR", SerializeUtils.DOUBLE.serialize(this.phaseR))
         .withCompound("RotR", SerializeUtils.DOUBLE.serialize(this.rotR))
         .build();
   }

   public static TaovTradeInfoData deserialize(CompoundTag tag) {
      return new TaovTradeInfoData(
         (Double)SerializeUtils.DOUBLE.deserialize(tag.m_128469_("PhaseS")),
         (Double)SerializeUtils.DOUBLE.deserialize(tag.m_128469_("RotS")),
         (Double)SerializeUtils.DOUBLE.deserialize(tag.m_128469_("PhaseC")),
         (Double)SerializeUtils.DOUBLE.deserialize(tag.m_128469_("RotC")),
         (Double)SerializeUtils.DOUBLE.deserialize(tag.m_128469_("PhaseR")),
         (Double)SerializeUtils.DOUBLE.deserialize(tag.m_128469_("RotR"))
      );
   }
}
