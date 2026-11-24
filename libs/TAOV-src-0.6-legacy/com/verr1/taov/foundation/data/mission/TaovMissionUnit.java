package com.verr1.taov.foundation.data.mission;

import com.verr1.controlcraft.utils.CompoundTagBuilder;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import com.verr1.taov.foundation.data.mission.reward.AbstractMissionReward;
import com.verr1.taov.foundation.data.mission.task.AbstractMissionTask;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;

public class TaovMissionUnit {
   public static final Serializer<TaovMissionUnit> SER = SerializeUtils.of(TaovMissionUnit::serialize, TaovMissionUnit::deserialize);
   public List<AbstractMissionTask> tasks;
   public List<AbstractMissionReward> rewards;
   public boolean cancelable = true;

   public TaovMissionUnit(List<AbstractMissionTask> tasks, List<AbstractMissionReward> rewards, boolean cancelable) {
      this.tasks = tasks;
      this.rewards = rewards;
      this.cancelable = cancelable;
   }

   public CompoundTag serialize() {
      return CompoundTagBuilder.create()
         .withCompound("tasks", SerializeUtils.ofList(AbstractMissionTask.SER).serialize(this.tasks))
         .withCompound("rewards", SerializeUtils.ofList(AbstractMissionReward.SER).serialize(this.rewards))
         .withCompound("cancelable", SerializeUtils.BOOLEAN.serialize(this.cancelable))
         .build();
   }

   public static TaovMissionUnit deserialize(CompoundTag tag) {
      return new TaovMissionUnit(
         (List<AbstractMissionTask>)SerializeUtils.ofList(AbstractMissionTask.SER).deserialize(tag.m_128469_("tasks")),
         (List<AbstractMissionReward>)SerializeUtils.ofList(AbstractMissionReward.SER).deserialize(tag.m_128469_("rewards")),
         (Boolean)SerializeUtils.BOOLEAN.deserialize(tag.m_128469_("cancelable"))
      );
   }

   public static TaovMissionUnit getDefault() {
      return new TaovMissionUnit(new ArrayList<>(), new ArrayList<>(), true);
   }
}
