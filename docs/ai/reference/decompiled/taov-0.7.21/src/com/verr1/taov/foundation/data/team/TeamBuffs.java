package com.verr1.taov.foundation.data.team;

import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import net.minecraft.nbt.CompoundTag;

public class TeamBuffs {
   public static final Serializer<TeamBuffs> SER = SerializeUtils.of(TeamBuffs::serialize, TeamBuffs::deserialize);
   public double aiStrengthBuff;
   public double shipConstructSpeed;
   public int additionAiDuration;

   public TeamBuffs(double aiStrengthBuff, double shipConstructSpeed, int additionAiDuration) {
      this.aiStrengthBuff = aiStrengthBuff;
      this.shipConstructSpeed = shipConstructSpeed;
      this.additionAiDuration = additionAiDuration;
   }

   public CompoundTag serialize() {
      return CompoundTagBuilder.create()
         .withCompound("aiStrengthBuff", SerializeUtils.DOUBLE.serialize(this.aiStrengthBuff))
         .withCompound("shipConstructSpeed", SerializeUtils.DOUBLE.serialize(this.shipConstructSpeed))
         .withCompound("additionAiDuration", SerializeUtils.INT.serialize(this.additionAiDuration))
         .build();
   }

   public static TeamBuffs deserialize(CompoundTag tag) {
      return new TeamBuffs(
         (Double)SerializeUtils.DOUBLE.deserialize(tag.m_128469_("aiStrengthBuff")),
         (Double)SerializeUtils.DOUBLE.deserialize(tag.m_128469_("shipConstructSpeed")),
         (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("additionAiDuration"))
      );
   }

   public static TeamBuffs getDefault() {
      return new TeamBuffs(0.0, 0.0, 0);
   }
}
