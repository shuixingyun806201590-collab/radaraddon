package com.verr1.taov.experimental_quest.legacy;

import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.experimental_quest.definition.QuestDefinition;
import com.verr1.taov.foundation.data.mission.TaovMissionUnit;
import com.verr1.taov.foundation.data.mission.json.RewardEntry;
import com.verr1.taov.foundation.data.mission.json.TaskEntry;
import com.verr1.taov.foundation.data.mission.reward.AbstractMissionReward;
import com.verr1.taov.foundation.data.mission.reward.EmeraldChequeMissionReward;
import com.verr1.taov.foundation.data.mission.reward.ExperienceMissionReward;
import com.verr1.taov.foundation.data.mission.reward.IslandFriendlinessMissionReward;
import com.verr1.taov.foundation.data.mission.reward.ItemStackMissionReward;
import com.verr1.taov.foundation.data.mission.reward.ReputationMissionReward;
import com.verr1.taov.foundation.data.mission.task.AbstractMissionTask;
import com.verr1.taov.foundation.data.mission.task.DamageShipMissionTask;
import com.verr1.taov.foundation.data.mission.task.DestroyAircraftMissionTask;
import com.verr1.taov.foundation.data.mission.task.DestroyShipAroundIslandMissionTask;
import com.verr1.taov.foundation.data.mission.task.DestroyShipMissionTask;
import com.verr1.taov.foundation.data.mission.task.DestroySpecificShipMissionTask;
import com.verr1.taov.foundation.data.mission.task.IslandDeliveryMissionTask;
import com.verr1.taov.foundation.data.mission.task.IslandTradeMissionTask;
import com.verr1.taov.util.TaovSerializers;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;

public final class LegacyQuestDefinitionFactory {
   private LegacyQuestDefinitionFactory() {
   }

   public static QuestDefinition fromMissionUnit(String definitionId, TaovMissionUnit unit) {
      List<QuestDefinition.TaskDefinition> tasks = new ArrayList<>();
      List<QuestDefinition.RewardDefinition> rewards = new ArrayList<>();

      for (int i = 0; i < unit.tasks.size(); i++) {
         tasks.add(fromMissionTask("task_" + i, unit.tasks.get(i)));
      }

      for (int i = 0; i < unit.rewards.size(); i++) {
         rewards.add(fromMissionReward("reward_" + i, unit.rewards.get(i)));
      }

      return new QuestDefinition(definitionId, tasks, rewards, unit.cancelable, new CompoundTag());
   }

   public static QuestDefinition.TaskOfferDefinition fromTaskEntry(TaskEntry entry) {
      return new QuestDefinition.TaskOfferDefinition(
         entry.id().toString(),
         fromMissionTask(entry.id().toString(), entry.template().copy()),
         entry.value(),
         entry.weight(),
         entry.requiredLevel(),
         entry.tags()
      );
   }

   public static QuestDefinition.RewardOfferDefinition fromRewardEntry(RewardEntry entry) {
      return new QuestDefinition.RewardOfferDefinition(
         entry.id().toString(),
         fromMissionReward(entry.id().toString(), entry.template().copy()),
         entry.value(),
         entry.weight(),
         entry.requiredLevel(),
         entry.tags()
      );
   }

   public static QuestDefinition.TaskDefinition fromMissionTask(String taskId, AbstractMissionTask task) {
      CompoundTag params = new CompoundTag();
      CompoundTag bindings = new CompoundTag();
      QuestDefinition.InitializerDefinition initializer = null;
      String conditionType;
      if (task instanceof DestroyShipMissionTask t) {
         params.m_128405_("destroyRequired", t.destroyRequired);
         params.m_128347_("requiredStrength", t.requiredStrength);
         conditionType = "taov_core:legacy_destroy_ships";
      } else if (task instanceof DamageShipMissionTask t) {
         params.m_128347_("damageRequired", t.damageRequired);
         conditionType = "taov_core:legacy_damage_ships";
      } else if (task instanceof DestroyAircraftMissionTask t) {
         params.m_128405_("destroyRequired", t.destroyRequired);
         params.m_128347_("requiredStrength", t.requiredStrength);
         conditionType = "taov_core:legacy_destroy_aircraft";
      } else if (task instanceof DestroySpecificShipMissionTask t) {
         params.m_128405_("destroyRequired", t.destroyRequired);
         params.m_128359_("namespace", t.namespace);
         params.m_128359_("name", t.name);
         conditionType = "taov_core:legacy_destroy_specific_ships";
      } else if (task instanceof DestroyShipAroundIslandMissionTask t) {
         params.m_128405_("destroyRequired", t.destroyRequired);
         params.m_128347_("requiredStrength", t.requiredStrength);
         if (t.islandKey != 0L) {
            putIslandBindings(bindings, t.islandKey, t.name1, t.name2);
         } else {
            initializer = nearbyIslandInitializer(9000);
         }

         conditionType = "taov_core:legacy_destroy_ships_around_island";
      } else if (task instanceof IslandTradeMissionTask t) {
         params.m_128359_("itemId", BuiltInRegistries.f_257033_.m_7981_(t.item.m_41720_()).toString());
         params.m_128405_("count", t.count);
         if (t.islandKey != 0L) {
            putIslandBindings(bindings, t.islandKey, t.name1, t.name2);
         } else {
            initializer = nearbyIslandInitializer(8000);
         }

         conditionType = "taov_core:legacy_island_trade";
      } else {
         if (!(task instanceof IslandDeliveryMissionTask t)) {
            throw new IllegalArgumentException("Unsupported legacy task type: " + task.getClass().getName());
         }

         params.m_128359_("itemId", BuiltInRegistries.f_257033_.m_7981_(t.item.m_41720_()).toString());
         params.m_128405_("count", t.count);
         if (t.islandKey != 0L) {
            putIslandBindings(bindings, t.islandKey, t.name1, t.name2);
         } else {
            initializer = nearbyIslandInitializer(6000);
         }

         conditionType = "taov_core:legacy_island_delivery";
      }

      QuestDefinition.ConditionDefinition condition = new QuestDefinition.ConditionDefinition(taskId + "/condition", conditionType, params, List.of());
      return new QuestDefinition.TaskDefinition(taskId, condition, initializer, bindings, new CompoundTag());
   }

   public static QuestDefinition.RewardDefinition fromMissionReward(String rewardId, AbstractMissionReward reward) {
      QuestDefinition.RewardActionDefinition action;
      if (reward instanceof ItemStackMissionReward r) {
         CompoundTag params = new CompoundTag();
         params.m_128365_("stacks", SerializeUtils.ofList(TaovSerializers.ITEM_STACK).serialize(r.stacks));
         action = new QuestDefinition.RewardActionDefinition(rewardId + "/action", "taov_core:legacy_give_item_stacks", params);
      } else if (reward instanceof IslandFriendlinessMissionReward r) {
         CompoundTag params = new CompoundTag();
         params.m_128359_("name1", r.name1);
         params.m_128359_("name2", r.name2);
         params.m_128347_("deltaFriendliness", r.deltaFriendliness);
         action = new QuestDefinition.RewardActionDefinition(rewardId + "/action", "taov_core:legacy_adjust_island_friendliness", params);
      } else if (reward instanceof ExperienceMissionReward r) {
         CompoundTag params = new CompoundTag();
         params.m_128405_("exp", r.exp);
         action = new QuestDefinition.RewardActionDefinition(rewardId + "/action", "taov_core:legacy_add_experience", params);
      } else if (reward instanceof ReputationMissionReward r) {
         CompoundTag params = new CompoundTag();
         params.m_128347_("addedReputation", r.addedReputation);
         action = new QuestDefinition.RewardActionDefinition(rewardId + "/action", "taov_core:legacy_adjust_reputation", params);
      } else {
         if (!(reward instanceof EmeraldChequeMissionReward)) {
            throw new IllegalArgumentException("Unsupported legacy reward type: " + reward.getClass().getName());
         }

         CompoundTag params = new CompoundTag();
         params.m_128405_("money", reward.serialize().m_128469_("extra").m_128451_("money"));
         action = new QuestDefinition.RewardActionDefinition(rewardId + "/action", "taov_core:legacy_add_vault_money", params);
      }

      return new QuestDefinition.RewardDefinition(rewardId, List.of(action), new CompoundTag());
   }

   private static QuestDefinition.InitializerDefinition nearbyIslandInitializer(int range) {
      CompoundTag params = new CompoundTag();
      params.m_128405_("range", range);
      return new QuestDefinition.InitializerDefinition("taov_core:legacy_bind_nearby_island", params);
   }

   private static void putIslandBindings(CompoundTag bindings, long islandKey, String name1, String name2) {
      bindings.m_128356_("islandKey", islandKey);
      bindings.m_128359_("name1", name1 == null ? "" : name1);
      bindings.m_128359_("name2", name2 == null ? "" : name2);
   }
}
