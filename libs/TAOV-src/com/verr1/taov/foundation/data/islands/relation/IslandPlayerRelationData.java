package com.verr1.taov.foundation.data.islands.relation;

import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import com.verr1.taov.foundation.type.world.IslandStatus;
import net.minecraft.nbt.CompoundTag;

public class IslandPlayerRelationData {
   public static final Serializer<IslandPlayerRelationData> SER = SerializeUtils.of(IslandPlayerRelationData::serialize, IslandPlayerRelationData::deserialize);
   public double friendliness;
   public boolean isAlly;
   public IslandStatus status;
   public int conflictPoints;
   public int timeLeft;
   public boolean isMetropolitan;

   public IslandPlayerRelationData(double friendliness, boolean isAlly, IslandStatus status, int conflictPoints, int timeLeft, boolean isMetropolitan) {
      this.friendliness = friendliness;
      this.isAlly = isAlly;
      this.status = status;
      this.conflictPoints = conflictPoints;
      this.timeLeft = timeLeft;
      this.isMetropolitan = isMetropolitan;
   }

   public CompoundTag serialize() {
      return CompoundTagBuilder.create()
         .withCompound("friendliness", SerializeUtils.DOUBLE.serialize(this.friendliness))
         .withCompound("isAlly", SerializeUtils.BOOLEAN.serialize(this.isAlly))
         .withCompound("status", SerializeUtils.ofEnum(IslandStatus.class).serialize(this.status))
         .withCompound("conflictPoints", SerializeUtils.INT.serialize(this.conflictPoints))
         .withCompound("timeLeft", SerializeUtils.INT.serialize(this.timeLeft))
         .withCompound("isMetropolitan", SerializeUtils.BOOLEAN.serialize(this.isMetropolitan))
         .build();
   }

   public static IslandPlayerRelationData deserialize(CompoundTag tag) {
      return new IslandPlayerRelationData(
         (Double)SerializeUtils.DOUBLE.deserialize(tag.m_128469_("friendliness")),
         (Boolean)SerializeUtils.BOOLEAN.deserialize(tag.m_128469_("isAlly")),
         (IslandStatus)SerializeUtils.ofEnum(IslandStatus.class).deserialize(tag.m_128469_("status")),
         (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("conflictPoints")),
         (Integer)SerializeUtils.INT.deserialize(tag.m_128469_("timeLeft")),
         (Boolean)SerializeUtils.BOOLEAN.deserialize(tag.m_128469_("isMetropolitan"))
      );
   }

   public static IslandPlayerRelationData getDefault() {
      return new IslandPlayerRelationData(0.5, false, IslandStatus.NORMAL, 0, -1, false);
   }

   public void limitFriendliness() {
      if (this.friendliness < 0.0) {
         this.friendliness = 0.0;
      }
   }
}
