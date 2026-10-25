package com.verr1.taov.foundation.data;

import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import com.verr1.taov.foundation.data.mission.TaovMissionUnit;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;

public class TaovMissionData {
   public static final Serializer<TaovMissionData> SER = SerializeUtils.of(TaovMissionData::serialize, TaovMissionData::deserialize);
   public List<TaovMissionUnit> missions;

   public TaovMissionData(List<TaovMissionUnit> missions) {
      this.missions = missions;
   }

   public CompoundTag serialize() {
      return CompoundTagBuilder.create().withCompound("missions", SerializeUtils.ofList(TaovMissionUnit.SER).serialize(this.missions)).build();
   }

   public static TaovMissionData deserialize(CompoundTag tag) {
      return new TaovMissionData((List<TaovMissionUnit>)SerializeUtils.ofList(TaovMissionUnit.SER).deserialize(tag.m_128469_("missions")));
   }

   public static TaovMissionData getDefault() {
      return new TaovMissionData(new ArrayList<>());
   }
}
