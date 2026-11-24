package com.verr1.taov.foundation.data.mission.task;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.controlcraft.utils.Serializer;
import com.verr1.taov.foundation.data.battles.AIDestroyType;
import com.verr1.taov.foundation.data.battles.AIVehicleBlackboard;
import com.verr1.taov.foundation.data.battles.TaovBattleData;
import com.verr1.taov.index.TaovMissionTasks;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

public abstract class AbstractMissionTask {
   public static final Serializer<AbstractMissionTask> SER = SerializeUtils.of(AbstractMissionTask::serialize, AbstractMissionTask::deserialize);
   public static final String DISPLAY_PREFIX = "screen.taov_core.mission";
   public boolean completed = false;

   public AbstractMissionTask(boolean completed) {
      this.completed = completed;
   }

   public abstract String typeId();

   public boolean addProgress(AIVehicleBlackboard blackboard, AIDestroyType destroyType, BlockPos destructPos) {
      return false;
   }

   public boolean addProgress() {
      return false;
   }

   public boolean addProgress(TaovBattleData battleData, double contribution, ServerLevel level) {
      return false;
   }

   public boolean addProgress(int damage) {
      return false;
   }

   public boolean addProgress(ItemStack stack, int count, long key, boolean isBuying) {
      return false;
   }

   public void onClaim(ServerLevel level, ServerPlayer player) {
   }

   public void initProcess(ServerLevel level, BlockPos pos, int missionLevel) {
   }

   protected void writeExtra(CompoundTag tag) {
   }

   protected void readExtra(CompoundTag tag) {
   }

   public List<Component> getDisplayComponents() {
      return this.getDisplayComponents(true);
   }

   public List<Component> getDisplayComponents(boolean showProgress) {
      return new ArrayList<>();
   }

   public CompoundTag serialize() {
      CompoundTag tag = new CompoundTag();
      tag.m_128359_("id", this.typeId());
      tag.m_128379_("completed", this.completed);
      CompoundTag extra = new CompoundTag();
      this.writeExtra(extra);
      tag.m_128365_("extra", extra);
      return tag;
   }

   public static AbstractMissionTask deserialize(CompoundTag tag) {
      String id = tag.m_128461_("id");
      boolean completed = tag.m_128471_("completed");
      AbstractMissionTask t = TaovMissionTasks.create(id, completed);
      t.readExtra(tag.m_128469_("extra"));
      return t;
   }

   public AbstractMissionTask copy() {
      return (AbstractMissionTask)SER.deserialize(this.serialize());
   }
}
